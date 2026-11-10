package com.example.islwordapp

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
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.Category
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.Executors

/**
 * Camera -> MediaPipe hand landmarks -> GestureBuffer -> ISLClassifier,
 * shared by practice mode (MainActivity) and the word game.
 *
 * Threading:
 *  - camera frames + landmark detection run on [cameraExecutor]
 *  - classification runs on [inferenceExecutor] (TFLite Interpreter is
 *    not thread-safe, so a single thread keeps it serial)
 *  - every [Listener] callback is delivered on the main thread
 *
 * The caller owns the camera permission request and calls [startCamera]
 * once it's granted, and must call [close] from onDestroy.
 */
class HandSignPipeline(
    private val activity: AppCompatActivity,
    private val previewView: PreviewView,
    private val listener: Listener,
    private val logTag: String = "ISL_APP"
) {

    interface Listener {
        fun onHandsDetected(count: Int) {}
        fun onFrameProgress(frames: Int, handVisible: Boolean) {}
        fun onClassifying() {}
        fun onResult(result: Result)
    }

    sealed interface Result {
        /** Recording ended without any frames that had a hand in them. */
        object NoFrames : Result

        class Success(val prediction: ISLClassifier.Prediction) : Result

        /** The classifier threw; details are in logcat. */
        object Error : Result
    }

    /**
     * Frames are only analysed while this returns true, e.g. the game only
     * needs the camera during its sign phase. Read on the camera thread.
     */
    @Volatile
    var isActive: () -> Boolean = { true }

    private val classifier = ISLClassifier(activity)

    /** Words the model can recognise, in model output order. */
    val labels: List<String> get() = classifier.labels

    /*
     * v6 model: 126 landmark features per frame; ISLClassifier turns the
     * 100 x 126 sequence into 100 x 252 (landmarks + motion). Recording is
     * manual (Record -> End); finish() pads/truncates to 100 frames.
     */
    private val gestureBuffer = GestureBuffer(modelLength = 100, numFeatures = 126, maxFrames = 200)

    private val handLandmarker: HandLandmarker = createHandLandmarker()
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val inferenceExecutor = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(activity)

    private var lastTimestampMs = 0L // camera thread only
    private var cameraStarted = false // main thread only

    @Volatile
    private var closed = false

    fun startRecording() {
        gestureBuffer.start()
    }

    /** End tapped. Safe to call more than once; only the first call classifies. */
    fun endRecording() {
        finishAndPredict()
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

            val result = handLandmarker.detectForVideo(mpImage, timestampMs)
            val handsCount = result.landmarks().size

            post { listener.onHandsDetected(handsCount) }

            if (!gestureBuffer.isRecording) return

            // Only keep frames that actually contain a hand.
            if (handsCount == 0) {
                val frames = gestureBuffer.progress()
                post { listener.onFrameProgress(frames, handVisible = false) }
                return
            }

            val hitSafetyCap = gestureBuffer.addFrame(resultTo126(result))
            val frames = gestureBuffer.progress()
            post { listener.onFrameProgress(frames, handVisible = true) }

            if (hitSafetyCap) {
                // Recording ran unusually long without End; finish it as if tapped.
                finishAndPredict()
            }
        } catch (e: Exception) {
            Log.e(logTag, "Frame processing error", e)
        } finally {
            imageProxy.close()
        }
    }

    /** Called from the main thread (End) or the camera thread (safety cap). */
    private fun finishAndPredict() {
        when (val take = gestureBuffer.finish()) {
            GestureBuffer.Take.AlreadyFinished -> return

            GestureBuffer.Take.Empty -> post { listener.onResult(Result.NoFrames) }

            is GestureBuffer.Take.Ready -> {
                post { listener.onClassifying() }

                inferenceExecutor.execute {
                    val result = try {
                        Result.Success(classifier.predict(take.sequence))
                    } catch (e: Exception) {
                        Log.e(logTag, "Prediction failed", e)
                        Result.Error
                    }
                    post { listener.onResult(result) }
                }
            }
        }
    }

    private fun post(block: () -> Unit) {
        mainExecutor.execute { if (!closed) block() }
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
}
