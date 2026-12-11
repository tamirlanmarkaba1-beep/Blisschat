package com.bliss.blisschat.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.bliss.blisschat.ui.components.Avatar

/** Vertical feed of short videos (swipe up/down, loops, tap = pause). */
@Composable
internal fun ShortsPager(
    clips: List<Post>, joined: List<String>,
    onOpenChannel: (String) -> Unit, onSubscribe: (Post) -> Unit, modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply { repeatMode = Player.REPEAT_MODE_ONE; playWhenReady = true }
    }
    DisposableEffect(Unit) { onDispose { player.release() } }
    val pager = rememberPagerState { clips.size }
    var paused by remember { mutableStateOf(false) }

    LaunchedEffect(pager.currentPage, clips.size) {
        if (clips.isEmpty()) return@LaunchedEffect
        val c = clips[pager.currentPage.coerceIn(0, clips.lastIndex)].content
        player.setMediaItem(MediaItem.fromUri(c.path)); player.prepare(); player.playWhenReady = true; paused = false
    }
    LaunchedEffect(paused) { player.playWhenReady = !paused }

    VerticalPager(pager, modifier.background(Color.Black), beyondViewportPageCount = 0) { page ->
        val p = clips[page]
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { paused = !paused }) {
            if (page == pager.currentPage) {
                AndroidView(
                    factory = { c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; this.player = player } },
                    update = { it.player = player }, modifier = Modifier.fillMaxSize()
                )
            } else {
                coil.compose.AsyncImage(p.content.text, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            }
            if (paused && page == pager.currentPage) Icon(Icons.Filled.PlayArrow, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.Center).size(84.dp))
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.35f)).padding(16.dp).padding(bottom = 72.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.chat.avatarUrl, p.chat.name.ifBlank { "?" }, size = 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.chat.name.ifBlank { "Канал" }, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("@" + p.chat.username, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
                    }
                    if (p.chat.id in joined) OutlinedButton(onClick = { onOpenChannel(p.chat.id) }, shape = RoundedCornerShape(20.dp)) { Text("канал", color = Color.White) }
                    else FilledTonalButton(onClick = { onSubscribe(p) }, shape = RoundedCornerShape(20.dp)) { Text("подписаться") }
                }
                if (p.content.caption.isNotBlank()) {
                    Spacer(Modifier.padding(top = 8.dp))
                    Text(p.content.caption, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
