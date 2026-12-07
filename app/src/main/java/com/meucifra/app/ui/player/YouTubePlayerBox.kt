package com.meucifra.app.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

@Composable
fun YouTubePlayerBox(
    videoId: String,
    onTimeUpdate: (Long) -> Unit,
    modifier: Modifier = Modifier,
    initialSeconds: Float = 0f
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnTimeUpdate = rememberUpdatedState(onTimeUpdate)
    var playerRef by remember { mutableStateOf<YouTubePlayer?>(null) }
    var loadedVideoId by remember { mutableStateOf<String?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            YouTubePlayerView(context).apply {
                lifecycleOwner.lifecycle.addObserver(this)
                addYouTubePlayerListener(object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) {
                        playerRef = youTubePlayer
                        loadedVideoId = videoId
                        youTubePlayer.cueVideo(videoId, initialSeconds)
                    }

                    override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                        currentOnTimeUpdate.value((second * 1000f).toLong())
                    }
                })
            }
        },
        update = {
            val player = playerRef
            if (player != null && loadedVideoId != videoId) {
                loadedVideoId = videoId
                player.cueVideo(videoId, initialSeconds)
            }
        },
        onRelease = { view ->
            lifecycleOwner.lifecycle.removeObserver(view)
            playerRef = null
            view.release()
        }
    )
}
