package com.bliss.blisschat.ui.feed

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.bliss.blisschat.AppContainer
import com.bliss.blisschat.Session
import com.bliss.blisschat.data.video.Short
import com.bliss.blisschat.data.video.ShortComment
import com.bliss.blisschat.ui.components.Avatar
import com.bliss.blisschat.ui.components.formatListTime
import kotlinx.coroutines.launch

/** TikTok-style feed: full-screen vertical videos, likes, comments, author profile, and a "+" to publish your own video. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(container: AppContainer, onBack: () -> Unit, onOpenProfile: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = (container.session.value as? Session.Ready)?.user
    val clips = remember { mutableStateListOf<Short>() }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val liked = remember { mutableStateMapOf<String, Boolean>() }
    val likeCount = remember { mutableStateMapOf<String, Int>() }
    val commentCount = remember { mutableStateMapOf<String, Int>() }
    var paused by remember { mutableStateOf(false) }
    var commentsFor by remember { mutableStateOf<Short?>(null) }
    var pickedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var stage by remember { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tick) {
        loading = true; error = null
        runCatching { container.shorts.latest(30) }
            .onSuccess { list -> clips.clear(); clips.addAll(list); list.forEach { likeCount[it.id] = it.likes; commentCount[it.id] = it.comments } }
            .onFailure { error = "Не удалось загрузить: " + (it.message ?: "ошибка") }
        loading = false
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) pickedUri = uri }

    val player = remember { ExoPlayer.Builder(ctx).build().apply { repeatMode = Player.REPEAT_MODE_ONE; playWhenReady = true } }
    DisposableEffect(Unit) { onDispose { player.release() } }
    val pager = rememberPagerState { clips.size }

    LaunchedEffect(pager.currentPage, clips.size) {
        if (clips.isEmpty()) return@LaunchedEffect
        val s = clips[pager.currentPage.coerceIn(0, clips.lastIndex)]
        player.setMediaItem(MediaItem.fromUri(s.url)); player.prepare(); paused = false; player.playWhenReady = true
        if (me != null && s.id !in liked) liked[s.id] = container.shorts.isLiked(s.id, me.uid)
    }
    LaunchedEffect(paused, commentsFor) { player.playWhenReady = !paused && commentsFor == null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            loading && clips.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            clips.isEmpty() -> Column(Modifier.align(Alignment.Center).padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error ?: "Пока нет видео", color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Нажмите «+» вверху справа и опубликуйте первое видео (до 1 минуты).", color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                TextButton(onClick = { tick++ }) { Text("Обновить") }
            }
            else -> VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 0) { page ->
                val s = clips[page]
                Box(Modifier.fillMaxSize().clickable { paused = !paused }) {
                    if (page == pager.currentPage) {
                        AndroidView(
                            factory = { c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; this.player = player } },
                            update = { it.player = player }, modifier = Modifier.fillMaxSize()
                        )
                    } else AsyncImage(s.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    if (paused && page == pager.currentPage) Icon(Icons.Filled.PlayArrow, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.Center).size(84.dp))

                    // author + caption
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.78f).navigationBarsPadding().padding(start = 16.dp, bottom = 24.dp)) {
                        Text("@" + s.authorName, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { onOpenProfile(s.authorId) })
                        Text(formatListTime(s.ts), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                        if (s.caption.isNotBlank()) Text(s.caption, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                    // actions
                    Column(
                        Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 10.dp, bottom = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(Modifier.clickable { onOpenProfile(s.authorId) }) { Avatar(s.authorAvatar, s.authorName.ifBlank { "?" }, size = 48.dp) }
                        val isLiked = liked[s.id] == true
                        Column(Modifier.clickable {
                            val m = me ?: return@clickable
                            val was = liked[s.id] == true
                            liked[s.id] = !was; likeCount[s.id] = (likeCount[s.id] ?: s.likes) + if (was) -1 else 1
                            scope.launch {
                                container.shorts.toggleLike(s.id, m.uid, was).onFailure {
                                    liked[s.id] = was; likeCount[s.id] = (likeCount[s.id] ?: 1) + if (was) 1 else -1
                                    toast = "Не удалось: " + (it.message ?: "ошибка")
                                }
                            }
                        }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.Favorite, "Нравится", tint = if (isLiked) Color(0xFFFF3B5C) else Color.White, modifier = Modifier.size(38.dp))
                            Text("${likeCount[s.id] ?: s.likes}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                        Column(Modifier.clickable { commentsFor = s }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.ChatBubble, "Комментарии", tint = Color.White, modifier = Modifier.size(36.dp))
                            Text("${commentCount[s.id] ?: s.comments}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                        if (me != null && (s.authorId == me.uid || me.isAdmin)) {
                            Icon(Icons.Filled.Delete, "Удалить", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(32.dp).clickable {
                                scope.launch { container.shorts.delete(s.id).onSuccess { clips.remove(s) }.onFailure { toast = "Не удалось удалить" } }
                            })
                        }
                    }
                }
            }
        }

        // top bar: back and "+"
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(44.dp).background(Color.White.copy(alpha = 0.22f), CircleShape).clickable(enabled = stage == null) {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                }, contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Add, "Создать видео", tint = Color.White, modifier = Modifier.size(28.dp)) }
        }
        stage?.let {
            Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp)); Text(it, color = Color.White)
            }
        }
        toast?.let { t ->
            LaunchedEffect(t) { kotlinx.coroutines.delay(3500); toast = null }
            Text(t, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 90.dp, start = 24.dp, end = 24.dp)
                .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(16.dp)).padding(12.dp))
        }
    }

    // caption before publishing
    pickedUri?.let { uri ->
        var caption by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pickedUri = null },
            title = { Text("Новое видео") },
            text = { OutlinedTextField(caption, { caption = it.take(300) }, label = { Text("Подпись (необязательно)") }) },
            confirmButton = {
                TextButton(onClick = {
                    val m = me; pickedUri = null
                    if (m != null) scope.launch {
                        container.shorts.publish(m, uri, caption) { stage = it }
                            .onSuccess { toast = "Видео опубликовано"; tick++ }
                            .onFailure { toast = "Не опубликовано: " + (it.message ?: "ошибка") }
                        stage = null
                    }
                }) { Text("Опубликовать") }
            },
            dismissButton = { TextButton(onClick = { pickedUri = null }) { Text("Отмена") } }
        )
    }

    commentsFor?.let { s ->
        val list = remember(s.id) { mutableStateListOf<ShortComment>() }
        var text by remember(s.id) { mutableStateOf("") }
        var busy by remember(s.id) { mutableStateOf(true) }
        LaunchedEffect(s.id) { runCatching { container.shorts.comments(s.id) }.onSuccess { list.clear(); list.addAll(it) }; busy = false }
        ModalBottomSheet(onDismissRequest = { commentsFor = null }) {
            Text("Комментарии", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            if (busy) CircularProgressIndicator(Modifier.padding(24.dp).align(Alignment.CenterHorizontally))
            else if (list.isEmpty()) Text("Пока нет комментариев. Напишите первым!", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            LazyColumn(Modifier.fillMaxWidth().height(320.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                items(list, key = { it.id }) { c ->
                    Row(Modifier.padding(vertical = 6.dp)) {
                        Box(Modifier.clickable { commentsFor = null; onOpenProfile(c.authorId) }) { Avatar(c.authorAvatar, c.authorName.ifBlank { "?" }, size = 36.dp) }
                        Spacer(Modifier.width(10.dp))
                        Column { Text(c.authorName, style = MaterialTheme.typography.labelLarge); Text(c.text) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it.take(500) }, Modifier.weight(1f), placeholder = { Text("Комментарий") }, shape = RoundedCornerShape(24.dp))
                IconButton(onClick = {
                    val m = me ?: return@IconButton
                    val t = text.trim(); if (t.isEmpty()) return@IconButton
                    text = ""
                    scope.launch {
                        container.shorts.addComment(s.id, m, t).onSuccess {
                            list.add(0, ShortComment(System.nanoTime().toString(), m.uid, m.title, m.avatarUrl, t, System.currentTimeMillis()))
                            commentCount[s.id] = (commentCount[s.id] ?: s.comments) + 1
                        }.onFailure { toast = "Не отправлено: " + (it.message ?: "ошибка") }
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, "Отправить") }
            }
        }
    }
}
