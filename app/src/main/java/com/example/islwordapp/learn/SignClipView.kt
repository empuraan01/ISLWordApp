package com.example.islwordapp.learn

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.util.AttributeSet
import android.util.Log
import android.view.Surface
import android.view.TextureView

/**
 * Loops a reference clip from assets/signs/<Word>.mp4, letterboxed to fit.
 * Use [hasClip] first and show a placeholder when it returns false.
 */
class SignClipView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : TextureView(context, attrs), TextureView.SurfaceTextureListener {

    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var pendingWord: String? = null
    private var slow = false

    init {
        surfaceTextureListener = this
    }

    fun play(word: String) {
        pendingWord = word
        if (surface != null) startPlayer(word)
    }

    fun replay() {
        player?.let {
            it.seekTo(0)
            it.start()
        } ?: pendingWord?.let { play(it) }
    }

    fun setSlow(enabled: Boolean) {
        slow = enabled
        player?.let { applySpeed(it) }
    }

    private fun startPlayer(word: String) {
        releasePlayer()
        try {
            val afd = context.assets.openFd(assetPath(word))
            player = MediaPlayer().apply {
                afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setSurface(surface)
                isLooping = true
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, w, h -> fitVideo(w, h) }
                setOnPreparedListener { mp ->
                    applySpeed(mp)
                    mp.start()
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            Log.e("ISL_CLIP", "Couldn't play clip for $word", e)
        }
    }

    private fun applySpeed(mp: MediaPlayer) {
        // A non-zero speed also resumes playback, which is what we want: clips always loop.
        try {
            mp.playbackParams = mp.playbackParams.setSpeed(if (slow) 0.5f else 1f)
        } catch (e: Exception) {
            Log.w("ISL_CLIP", "Playback speed not supported", e)
        }
    }

    private fun fitVideo(videoW: Int, videoH: Int) {
        if (videoW == 0 || videoH == 0 || width == 0 || height == 0) return
        val viewRatio = width.toFloat() / height
        val videoRatio = videoW.toFloat() / videoH
        val (sx, sy) = if (videoRatio > viewRatio) 1f to viewRatio / videoRatio else videoRatio / viewRatio to 1f
        setTransform(Matrix().apply { setScale(sx, sy, width / 2f, height / 2f) })
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        surface = Surface(st)
        pendingWord?.let { startPlayer(it) }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
        player?.let { fitVideo(it.videoWidth, it.videoHeight) }
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        releasePlayer()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    companion object {
        private const val DIR = "signs"

        private fun assetPath(word: String) = "$DIR/$word.mp4"

        fun hasClip(context: Context, word: String): Boolean =
            context.assets.list(DIR)?.contains("$word.mp4") == true
    }
}
