package com.example.islwordapp.ui

import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.islwordapp.AppSettings
import com.example.islwordapp.R
import com.example.islwordapp.camera.CaptureMode
import com.example.islwordapp.camera.CaptureState
import com.example.islwordapp.camera.FramingAnalyzer
import com.example.islwordapp.camera.FramingStatus
import com.example.islwordapp.camera.HandFrame
import com.example.islwordapp.camera.HandOverlayView
import com.example.islwordapp.camera.HandSignPipeline
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.util.Locale

/**
 * The camera area shared by Practice and the game (layout view_camera_stage):
 * preview + hand skeleton, framing chip, hands-free/manual toggle,
 * countdown, status line, capture buttons and the permission overlay.
 *
 * Construct in onCreate; forward onResume/onDestroy to [onResume]/[close].
 */
class CameraStage(
    private val activity: AppCompatActivity,
    root: View,
    private val callbacks: Callbacks,
    logTag: String
) : HandSignPipeline.Listener {

    interface Callbacks {
        /** A new attempt began (Start tapped); clear the previous result. */
        fun onCaptureStarted() {}
        fun onCaptureResult(result: HandSignPipeline.Result)
    }

    private val overlay: HandOverlayView = root.findViewById(R.id.handOverlay)
    private val tvFraming: TextView = root.findViewById(R.id.tvFraming)
    private val tvCountdown: TextView = root.findViewById(R.id.tvCountdown)
    private val tvStatus: TextView = root.findViewById(R.id.tvCaptureStatus)
    private val progress: LinearProgressIndicator = root.findViewById(R.id.captureProgress)
    private val btnCapture: MaterialButton = root.findViewById(R.id.btnCapture)
    private val btnDone: MaterialButton = root.findViewById(R.id.btnDone)
    private val modeToggle: MaterialButtonToggleGroup = root.findViewById(R.id.modeToggle)

    private val settings = AppSettings(activity)

    val pipeline = HandSignPipeline(activity, root.findViewById(R.id.previewView), this, logTag)

    private val gate = CameraPermissionGate(activity, root.findViewById(R.id.permissionOverlay)) {
        pipeline.startCamera()
    }

    private var state = CaptureState.IDLE
    private var framing: FramingStatus? = null

    /** When false, Start is disabled (e.g. the game round is over). */
    var interactive: Boolean = true
        set(value) {
            field = value
            render()
        }

    init {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        pipeline.captureMode = settings.captureMode
        modeToggle.check(
            if (pipeline.captureMode == CaptureMode.AUTO) R.id.btnModeAuto else R.id.btnModeManual
        )
        modeToggle.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val mode = if (id == R.id.btnModeAuto) CaptureMode.AUTO else CaptureMode.MANUAL
            if (mode != pipeline.captureMode) {
                pipeline.cancel()
                pipeline.captureMode = mode
                settings.captureMode = mode
                state = CaptureState.IDLE
                render()
            }
        }

        btnCapture.setOnClickListener { onCapturePressed() }
        btnDone.setOnClickListener { pipeline.endRecording() }

        showFraming(FramingStatus.NO_HANDS)
        gate.check()
        render()
    }

    fun onResume() = gate.check()

    fun close() = pipeline.close()

    /** Stop any capture in progress and clear the skeleton (e.g. leaving the sign phase). */
    fun reset() {
        pipeline.cancel()
        overlay.clear()
        state = CaptureState.IDLE
        render()
    }

    private fun onCapturePressed() {
        when (state) {
            CaptureState.IDLE -> {
                callbacks.onCaptureStarted()
                if (pipeline.captureMode == CaptureMode.AUTO) {
                    pipeline.arm()
                    state = CaptureState.WAITING_FOR_HANDS
                } else {
                    pipeline.startRecording()
                    state = CaptureState.RECORDING
                }
                progress.progress = 0
                render()
            }
            CaptureState.WAITING_FOR_HANDS, CaptureState.COUNTDOWN, CaptureState.RECORDING -> {
                pipeline.cancel()
                state = CaptureState.IDLE
                render()
            }
            CaptureState.PROCESSING -> Unit
        }
    }

    // ---- HandSignPipeline.Listener (main thread) ----

    override fun onLandmarks(frame: HandFrame) {
        overlay.show(frame)
        showFraming(FramingAnalyzer.analyze(frame.hands))
    }

    override fun onCaptureStateChanged(state: CaptureState, countdownSecondsLeft: Int) {
        // tvStatus is a polite live region, so screen readers hear changes.
        this.state = state
        render(countdownSecondsLeft)
    }

    override fun onFrameProgress(frames: Int, targetFrames: Int) {
        progress.max = targetFrames
        progress.setProgressCompat(frames, true)
    }

    override fun onResult(result: HandSignPipeline.Result) {
        callbacks.onCaptureResult(result)
    }

    // ---- Rendering ----

    private fun render(countdown: Int = 0) {
        val auto = pipeline.captureMode == CaptureMode.AUTO

        tvCountdown.visibility = if (state == CaptureState.COUNTDOWN) View.VISIBLE else View.GONE
        if (state == CaptureState.COUNTDOWN) {
            tvCountdown.text = String.format(Locale.getDefault(), "%d", countdown)
            tvCountdown.contentDescription = activity.getString(R.string.cd_countdown, countdown)
        }

        tvStatus.setText(
            when (state) {
                CaptureState.IDLE -> if (auto) R.string.capture_idle_auto else R.string.capture_idle_manual
                CaptureState.WAITING_FOR_HANDS -> R.string.capture_waiting
                CaptureState.COUNTDOWN -> R.string.capture_countdown
                CaptureState.RECORDING -> if (auto) R.string.capture_recording_auto else R.string.capture_recording_manual
                CaptureState.PROCESSING -> R.string.capture_processing
            }
        )

        when (state) {
            CaptureState.RECORDING -> {
                progress.visibility = View.VISIBLE
                if (progress.isIndeterminate) {
                    progress.visibility = View.INVISIBLE // must be hidden to switch mode
                    progress.isIndeterminate = false
                    progress.visibility = View.VISIBLE
                }
            }
            CaptureState.PROCESSING -> {
                if (!progress.isIndeterminate) {
                    progress.visibility = View.INVISIBLE
                    progress.isIndeterminate = true
                }
                progress.visibility = View.VISIBLE
            }
            else -> progress.visibility = View.INVISIBLE
        }

        val capturing = state == CaptureState.WAITING_FOR_HANDS ||
            state == CaptureState.COUNTDOWN || state == CaptureState.RECORDING
        btnCapture.setText(if (capturing) R.string.capture_cancel else R.string.capture_start)
        btnCapture.isEnabled = interactive && state != CaptureState.PROCESSING

        btnDone.visibility = if (auto) View.GONE else View.VISIBLE
        btnDone.isEnabled = state == CaptureState.RECORDING

        val idle = state == CaptureState.IDLE
        for (i in 0 until modeToggle.childCount) modeToggle.getChildAt(i).isEnabled = idle
    }

    private fun showFraming(status: FramingStatus) {
        if (status == framing) return
        framing = status
        tvFraming.setText(
            when (status) {
                FramingStatus.NO_HANDS -> R.string.framing_no_hands
                FramingStatus.TOO_CLOSE -> R.string.framing_too_close
                FramingStatus.TOO_FAR -> R.string.framing_too_far
                FramingStatus.OFF_CENTER -> R.string.framing_off_center
                FramingStatus.GOOD -> R.string.framing_good
            }
        )
        tvFraming.applyCameraPill(
            if (status == FramingStatus.GOOD) R.color.camera_good else R.color.camera_warn
        )
        if (status == FramingStatus.NO_HANDS) overlay.clear()
    }
}
