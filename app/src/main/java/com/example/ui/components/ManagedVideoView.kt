package com.example.ui.components

import android.media.MediaPlayer
import android.widget.VideoView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Stops playback, clears listeners, and suspends the underlying [VideoView] media player
 * so native decoder buffers and audio focus are released promptly on disposal.
 */
fun releaseVideoViewResources(videoView: VideoView?) {
    if (videoView == null) return
    runCatching { videoView.setOnPreparedListener(null) }
    runCatching { videoView.setOnCompletionListener(null) }
    runCatching { videoView.setOnErrorListener(null) }
    runCatching {
        if (videoView.isPlaying) {
            videoView.pause()
        }
    }
    runCatching { videoView.stopPlayback() }
    runCatching { videoView.suspend() }
}

@Composable
fun ManagedVideoPlayer(
    videoKey: String,
    paused: Boolean,
    modifier: Modifier = Modifier,
    seekToMs: Long? = null,
    looping: Boolean = true,
    onPreparedPlayer: ((MediaPlayer) -> Unit)? = null,
    onVideoViewReady: ((VideoView?) -> Unit)? = null,
    onError: ((what: Int, extra: Int) -> Unit)? = null,
    configureSource: (VideoView) -> Unit,
) {
    key(videoKey) {
        val lifecycleOwner = LocalLifecycleOwner.current
        var activeVideoView by remember { mutableStateOf<VideoView?>(null) }
        var isPrepared by remember { mutableStateOf(false) }
        var isDisposed by remember { mutableStateOf(false) }
        val latestPaused by rememberUpdatedState(paused)
        val latestSeekToMs by rememberUpdatedState(seekToMs)
        val latestOnPrepared by rememberUpdatedState(onPreparedPlayer)
        val latestOnReady by rememberUpdatedState(onVideoViewReady)
        val latestOnError by rememberUpdatedState(onError)

        DisposableEffect(videoKey, lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                val vv = activeVideoView ?: return@LifecycleEventObserver
                when (event) {
                    Lifecycle.Event.ON_PAUSE,
                    Lifecycle.Event.ON_STOP -> {
                        runCatching {
                            if (vv.isPlaying) vv.pause()
                        }
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        if (isPrepared && !latestPaused && !isDisposed) {
                            runCatching {
                                if (!vv.isPlaying) vv.start()
                            }
                        }
                    }
                    else -> {}
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                isDisposed = true
                isPrepared = false
                lifecycleOwner.lifecycle.removeObserver(observer)
                val vv = activeVideoView
                activeVideoView = null
                latestOnReady?.invoke(null)
                releaseVideoViewResources(vv)
            }
        }

        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    activeVideoView = this
                    latestOnReady?.invoke(this)
                    setOnErrorListener { _, what, extra ->
                        isPrepared = false
                        if (!isDisposed) {
                            latestOnError?.invoke(what, extra)
                        }
                        true
                    }
                    setOnPreparedListener { mp ->
                        if (isDisposed) {
                            releaseVideoViewResources(this)
                            return@setOnPreparedListener
                        }
                        isPrepared = true
                        runCatching { mp.isLooping = looping }
                        latestSeekToMs?.let { seekPos ->
                            runCatching { seekTo(seekPos.toInt()) }
                        }
                        latestOnPrepared?.invoke(mp)
                        if (!latestPaused) {
                            runCatching { start() }
                        }
                    }
                    configureSource(this)
                }
            },
            update = { vv ->
                activeVideoView = vv
                latestOnReady?.invoke(vv)
                if (!isPrepared || isDisposed) return@AndroidView
                if (paused) {
                    runCatching { if (vv.isPlaying) vv.pause() }
                } else {
                    runCatching { if (!vv.isPlaying) vv.start() }
                }
            },
            modifier = modifier,
        )
    }
}
