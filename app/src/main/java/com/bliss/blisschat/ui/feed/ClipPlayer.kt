package com.bliss.blisschat.ui.feed

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import java.io.File

/** A disk cache for the feed: a video that has been seen (or pre-loaded) plays at once the next time. */
@androidx.annotation.OptIn(UnstableApi::class)
object ShortsCache {
    @Volatile private var cache: SimpleCache? = null

    fun factory(context: Context): DataSource.Factory {
        val app = context.applicationContext
        val c = cache ?: synchronized(this) {
            cache ?: SimpleCache(File(app.cacheDir, "shorts"), LeastRecentlyUsedCacheEvictor(300L * 1024 * 1024), StandaloneDatabaseProvider(app)).also { cache = it }
        }
        return CacheDataSource.Factory().setCache(c)
            .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory().setConnectTimeoutMs(8_000).setReadTimeoutMs(12_000))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}

/**
 * One video with its own player. [prepare] starts loading (used for the page you are on and its neighbours, so that a swipe
 * shows the next video at once); [play] actually plays it. The thumbnail covers the video until the first frame is drawn.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ClipPlayer(url: String, thumb: String, prepare: Boolean, play: Boolean, modifier: Modifier = Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    var ready by remember(url) { mutableStateOf(false) }
    val player = remember(url) {
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(ShortsCache.factory(ctx))).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(MediaItem.fromUri(url))
            addListener(object : Player.Listener { override fun onRenderedFirstFrame() { ready = true } })
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(prepare, player) { if (prepare) player.prepare() }
    LaunchedEffect(play, prepare, player) { player.playWhenReady = play && prepare }
    Box(modifier) {
        if (prepare) AndroidView(
            factory = { c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; setShutterBackgroundColor(android.graphics.Color.TRANSPARENT); this.player = player } },
            update = { it.player = player }, modifier = Modifier.fillMaxSize()
        )
        if (!ready && thumb.isNotBlank()) AsyncImage(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}
