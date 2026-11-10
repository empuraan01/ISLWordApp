package com.example.islwordapp

/**
 * Collects hand-landmark frames between Record and End.
 *
 * Thread-safe: frames are added from the camera thread while Record/End
 * are tapped on the main thread, so every method is synchronized.
 */
class GestureBuffer(
    private val modelLength: Int = 100,
    private val numFeatures: Int = 126,
    private val maxFrames: Int = 200 // safety cap in case End is never tapped
) {
    /** Outcome of [finish]. */
    sealed interface Take {
        /** Someone else already finished this recording (End tap vs safety cap). */
        object AlreadyFinished : Take

        /** Recording finished but no hand frames were captured. */
        object Empty : Take

        /** Fixed-length sequence ready for the model. */
        class Ready(val sequence: Array<FloatArray>) : Take
    }

    private val frames = mutableListOf<FloatArray>()

    // True from start() until finish() hands the recording off. Stays true
    // after the safety cap stops collection, so finish() still delivers it.
    private var pending = false

    @get:Synchronized
    var isRecording: Boolean = false
        private set

    @Synchronized
    fun start() {
        frames.clear()
        isRecording = true
        pending = true
    }

    /**
     * Stops collecting and hands off the recording exactly once.
     * A second caller (e.g. End tapped as the safety cap fires) gets
     * [Take.AlreadyFinished] and should do nothing.
     */
    @Synchronized
    fun finish(): Take {
        if (!pending) return Take.AlreadyFinished

        isRecording = false
        pending = false

        val take = if (frames.isEmpty()) Take.Empty else Take.Ready(buildSequence())
        frames.clear()
        return take
    }

    /**
     * Adds a frame while recording.
     * Returns true if the safety cap was just hit (auto-stopped).
     */
    @Synchronized
    fun addFrame(frame: FloatArray): Boolean {
        if (!isRecording) return false
        if (frame.size != numFeatures) return false

        frames.add(frame)

        if (frames.size >= maxFrames) {
            isRecording = false
            return true
        }

        return false
    }

    @Synchronized
    fun progress(): Int {
        return frames.size
    }

    /**
     * Builds the fixed-length sequence the model expects.
     * Fewer frames than modelLength -> zero-padded.
     * More frames than modelLength -> only the first modelLength used.
     */
    private fun buildSequence(): Array<FloatArray> {
        val output = Array(modelLength) { FloatArray(numFeatures) }

        val n = minOf(frames.size, modelLength)

        for (i in 0 until n) {
            output[i] = frames[i].copyOf()
        }

        return output
    }
}
