package com.example.islwordapp.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.example.islwordapp.GestureBuffer
import com.example.islwordapp.ISLClassifier
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.Category
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Camera -> MediaPipe hand landmarks -> GestureBuffer -> ISLClassifier,
 * shared by every camera screen.
 *
 * Capture modes:
 *  - [CaptureMode.AUTO]: [arm] once; [AutoCaptureController] counts down
 *    when hands appear, records, and stops by itself.
 *  - [CaptureMode.MANUAL]: [startRecording] / [endRecording].
 *
 * Threading:
 *  - camera frames + landmark detection run on [cameraExecutor]
 *  - classification runs on [inferenceExecutor] (TFLite Interpreter is
 *    not thread-safe, so a single thread keeps it serial)
 *  - every [Listener] callback is delivered on the main thread
 *
 * The caller owns the camera permission and calls [startCamera] once it's
 * granted, and must call [close] from onDestroy.
 */
class HandSignPipeline(
    private val activity: AppCompatActivity,
    private val previewView: PreviewView,
    private val listener: Listener,
    private val logTag: String = "ISL_APP"
) {

    interface Listener {
        fun onLandmarks(frame: HandFrame) {}
        fun onCaptureStateChanged(state: CaptureState, countdownSecondsLeft: Int) {}
        fun onFrameProgress(frames: Int, targetFrames: Int) {}
        fun onResult(result: Result)
    }

    sealed interface Result {
        /** Recording ended without any frames that had a hand in them. */
        data class NoFrames(val stats: CaptureStats) : Result

        data class Success(
            val prediction: ISLClassifier.Prediction,
            val stats: CaptureStats
        ) : Result

        /** The classifier threw; details are in logcat. */
        object Error : Result
    }

    /**
     * Frames are only analysed while this returns true, e.g. the game
     * pauses the camera during its word-search warm-up. Read on the camera thread.
     */
    @Volatile
    var isActive: () -> Boolean = { true }

    @Volatile
    var captureMode: CaptureMode = CaptureMode.AUTO

    private val classifier = ISLClassifier(activity)

    /** Words the model can recognise, in model output order. */
    val labels: List<String> get() = classifier.labels

    /*
     * v6 model: 126 landmark features per frame; ISLClassifier turns the
     * 100 x 126 sequence into 100 x 252 (landmarks + motion). finish()
     * pads/truncates to 100 frames. Manual mode is capped at 200 frames.
     */
    private val gestureBuffer = GestureBuffer(
        modelLength = MODEL_FRAMES,
        numFeatures = 126,
        maxFrames = MANUAL_MAX_FRAMES
    )
    private val autoCapture = AutoCaptureController(maxFrames = MODEL_FRAMES)

    private val handLandmarker: HandLandmarker = createHandLandmarker()
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val inferenceExecutor = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(activity)

    // Camera thread only.
    private var lastTimestampMs = 0L
    private var lastFrameMs = 0L
    private var frameIntervalEmaMs = 0f
    private var noHandFrames = 0
    private var lastPostedState: CaptureState? = null
    private var lastPostedCountdown = -1

    private var cameraStarted = false // main thread only

    @Volatile
    private var closed = false

    /** Manual mode keeps the full 200-frame cap; auto stops at the model length. */
    val targetFrames: Int
        get() = if (captureMode == CaptureMode.AUTO) MODEL_FRAMES else MANUAL_MAX_FRAMES

    // ---- Capture control (main thread) ----

    /** Auto mode: wait for hands, count down, record, stop by itself. */
    fun arm() {
        onCameraThread {
            autoCapture.arm()
            postState(CaptureState.WAITING_FOR_HANDS, 0)
        }
    }

    /** Manual mode: start collecting frames now. */
    fun startRecording() {
        onCameraThread {
            noHandFrames = 0
            gestureBuffer.start()
            postState(CaptureState.RECORDING, 0)
        }
    }

    /** Manual mode End. Safe to call more than once; only the first classifies. */
    fun endRecording() {
        onCameraThread { finishAndPredict() }
    }

    /** Abandon whatever is in progress and go back to IDLE. */
    fun cancel() {
        onCameraThread {
            autoCapture.reset()
            gestureBuffer.finish() // discard
            postState(CaptureState.IDLE, 0)
        }
    }

    /** Binds preview + analysis to the activity lifecycle. No-op if already started. */
    fun startCamera() {
        if (cameraStarted) return
        cameraStarted = true

        val cameraProviderFuture = ProcessCameraProvider.getInstance(activity)

        cameraProviderFuture.addListener({
            if (closed) return@addListener
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(previewView.surfaceProvider)

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysis.setAnalyzer(cameraExecutor) { imageProxy -> processFrame(imageProxy) }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    activity,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    analysis
                )
            } catch (e: Exception) {
                Log.e(logTag, "Camera binding failed", e)
            }
        }, mainExecutor)
    }

    /**
     * Releases both models on the threads that use them, after any
     * in-flight work, so nothing is freed mid-detect or mid-predict.
     */
    fun close() {
        closed = true
        cameraExecutor.execute { handLandmarker.close() }
        cameraExecutor.shutdown()
        inferenceExecutor.execute { classifier.close() }
        inferenceExecutor.shutdown()
    }

    private fun createHandLandmarker(): HandLandmarker {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("hand_landmarker.task")
            .build()

        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.VIDEO)
            .setNumHands(2)
            .setMinHandDetectionConfidence(0.5f)
            .setMinHandPresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build()

        return HandLandmarker.createFromOptions(activity, options)
    }

    // ---- Camera thread ----

    private fun processFrame(imageProxy: ImageProxy) {
        try {
            if (closed || !isActive()) return

            val bitmap = rotateBitmap(imageProxy.toBitmap(), imageProxy.imageInfo.rotationDegrees)
            val mpImage = BitmapImageBuilder(bitmap).build()

            // VIDEO mode requires strictly increasing timestamps.
            var timestampMs = System.currentTimeMillis()
            if (timestampMs <= lastTimestampMs) {
                timestampMs = lastTimestampMs + 1
            }
            lastTimestampMs = timestampMs
            trackFps(timestampMs)

            val result = handLandmarker.detectForVideo(mpImage, timestampMs)
            val handsVisible = result.landmarks().isNotEmpty()

            val frame = toHandFrame(result, bitmap.width, bitmap.height)
            post { listener.onLandmarks(frame) }

            if (captureMode == CaptureMode.AUTO) {
                val step = autoCapture.onFrame(timestampMs, handsVisible, gestureBuffer.progress())
                if (step.startRecording) {
                    noHandFrames = 0
                    gestureBuffer.start()
                }
                if (step.stopRecording) {
                    finishAndPredict()
                    return
                }
                if (!gestureBuffer.isRecording) {
                    postState(step.state, step.countdownSecondsLeft)
                }
            }

            if (!gestureBuffer.isRecording) return
            postState(CaptureState.RECORDING, 0)

            // Only keep frames that actually contain a hand.
            if (!handsVisible) {
                noHandFrames++
                return
            }

            val hitSafetyCap = gestureBuffer.addFrame(resultTo126(result))
            val frames = gestureBuffer.progress()
            val target = targetFrames
            post { listener.onFrameProgress(frames, target) }

            if (hitSafetyCap) {
                // Manual recording ran unusually long without End; finish it as if tapped.
                finishAndPredict()
            }
        } catch (e: Exception) {
            Log.e(logTag, "Frame processing error", e)
        } finally {
            imageProxy.close()
        }
    }

    /** Camera thread. Hands the recording to the inference thread. */
    private fun finishAndPredict() {
        val stats = CaptureStats(
            framesRecorded = gestureBuffer.progress(),
            noHandFrames = noHandFrames,
            fps = currentFps()
        )

        when (val take = gestureBuffer.finish()) {
            GestureBuffer.Take.AlreadyFinished -> return

            GestureBuffer.Take.Empty -> {
                autoCapture.reset()
                postState(CaptureState.IDLE, 0)
                post { listener.onResult(Result.NoFrames(stats)) }
            }

            is GestureBuffer.Take.Ready -> {
                postState(CaptureState.PROCESSING, 0)

                inferenceExecutor.execute {
                    val result = try {
                        Result.Success(classifier.predict(take.sequence), stats)
                    } catch (e: Exception) {
                        Log.e(logTag, "Prediction failed", e)
                        Result.Error
                    }
                    onCameraThread {
                        autoCapture.reset()
                        postState(CaptureState.IDLE, 0)
                    }
                    post { listener.onResult(result) }
                }
            }
        }
    }

    /** Only posts when something changed, to avoid flooding the main thread. */
    private fun postState(state: CaptureState, countdown: Int) {
        if (state == lastPostedState && countdown == lastPostedCountdown) return
        lastPostedState = state
        lastPostedCountdown = countdown
        post { listener.onCaptureStateChanged(state, countdown) }
    }

    private fun trackFps(nowMs: Long) {
        if (lastFrameMs > 0) {
            val interval = (nowMs - lastFrameMs).toFloat()
            frameIntervalEmaMs = if (frameIntervalEmaMs == 0f) interval else 0.9f * frameIntervalEmaMs + 0.1f * interval
        }
        lastFrameMs = nowMs
    }

    private fun currentFps(): Float = if (frameIntervalEmaMs > 0f) 1000f / frameIntervalEmaMs else 0f

    /** Runs [block] on the camera thread unless the pipeline is closed. */
    private fun onCameraThread(block: () -> Unit) {
        if (closed) return
        try {
            cameraExecutor.execute { if (!closed) block() }
        } catch (e: RejectedExecutionException) {
            // Closed between the check and the submit; nothing to do.
        }
    }

    private fun post(block: () -> Unit) {
        if (closed) return
        mainExecutor.execute { if (!closed) block() }
    }

    private fun toHandFrame(result: HandLandmarkerResult, width: Int, height: Int): HandFrame {
        val hands = result.landmarks().map { hand ->
            FloatArray(hand.size * 2).also { out ->
                hand.forEachIndexed { j, lm ->
                    out[2 * j] = lm.x()
                    out[2 * j + 1] = lm.y()
                }
            }
        }
        return HandFrame(hands, width, height)
    }

    /** Left hand -> features 0..62, right hand -> 63..125, missing hand stays zero. */
    private fun resultTo126(result: HandLandmarkerResult): FloatArray {
        val output = FloatArray(126)
        val landmarks = result.landmarks()
        val handedness = result.handedness()

        for (i in landmarks.indices) {
            val offset = when (getHandLabel(handedness, i)) {
                "Left" -> 0
                "Right" -> 63
                else -> continue
            }

            val hand = landmarks[i]
            for (j in 0 until minOf(hand.size, 21)) {
                val lm = hand[j]
                val base = offset + j * 3
                output[base] = lm.x()
                output[base + 1] = lm.y()
                output[base + 2] = lm.z()
            }
        }
        return output
    }

    private fun getHandLabel(handedness: List<List<Category>>, index: Int): String? {
        if (index >= handedness.size) return null
        if (handedness[index].isEmpty()) return null
        return handedness[index][0].categoryName()
    }

    private fun rotateBitmap(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    companion object {
        const val MODEL_FRAMES = 100
        const val MANUAL_MAX_FRAMES = 200
    }
}
