package com.bliss.blisschat.data.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.bliss.blisschat.data.Chat
import com.bliss.blisschat.data.UserProfile
import com.bliss.blisschat.data.economy.EconomyRepository
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.pow

/** One page of a slide post: a picture, an animation (gif / animated webp) or a short video. */
data class Slide(val type: String, val url: String, val thumb: String = "", val dur: Int = 0) {
    val isVideo get() = type == "video"
}

/** One post of the feed: a video or a set of slides. [channelId] is set when it was published on behalf of a channel. */
data class Short(
    val id: String, val authorId: String, val authorName: String, val authorAvatar: String,
    val url: String, val thumb: String, val w: Int, val h: Int, val dur: Int, val caption: String,
    val ts: Long, val likes: Int, val comments: Int,
    val channelId: String = "", val channelName: String = "", val channelAvatar: String = "",
    val slides: List<Slide> = emptyList()
) {
    val isSlides get() = slides.isNotEmpty()
    /** The key people follow: the channel, or the author. */
    val ownerKey get() = channelId.ifBlank { authorId }
    val shownName get() = channelName.ifBlank { authorName }
    val shownAvatar get() = channelAvatar.ifBlank { authorAvatar }
}

data class ShortComment(val id: String, val authorId: String, val authorName: String, val authorAvatar: String, val text: String, val ts: Long)

/**
 * The TikTok-style feed. videos/{id} holds the links (files live in Supabase); videos/{id}/likes/{uid} marks a like;
 * videos/{id}/comments/{id} are the comments. Counters are kept on the video document.
 * users/{me}/following/{key} are the subscriptions (key = author uid or channel id).
 */
class ShortsRepository(private val context: Context, private val economy: EconomyRepository) {
    private val db get() = FirebaseFirestore.getInstance()
    private val videos get() = db.collection("videos")
    private val store = VideoStore(context.applicationContext)
    private val prefs = context.applicationContext.getSharedPreferences("shorts", Context.MODE_PRIVATE)

    // The list is kept in memory for a while, so that reopening the feed is instant and costs no reads.
    private var cached: List<Short> = emptyList()
    private var cachedAt = 0L
    private var following: Set<String> = emptySet()
    private var followingFor = ""

    @Suppress("UNCHECKED_CAST")
    private fun DocumentSnapshot.toShort(): Short? {
        val url = getString("url") ?: return null
        val slides = (get("slides") as? List<*>).orEmpty().mapNotNull { raw ->
            val m = raw as? Map<String, Any?> ?: return@mapNotNull null
            Slide(m["t"] as? String ?: "image", m["u"] as? String ?: return@mapNotNull null, m["th"] as? String ?: "", (m["d"] as? Number)?.toInt() ?: 0)
        }
        return Short(
            id, getString("authorId").orEmpty(), getString("authorName").orEmpty(), getString("authorAvatar").orEmpty(),
            url, getString("thumb").orEmpty(), (getLong("w") ?: 0).toInt(), (getLong("h") ?: 0).toInt(), (getLong("dur") ?: 0).toInt(),
            getString("caption").orEmpty(), getLong("ts") ?: 0L, (getLong("likeCount") ?: 0).toInt(), (getLong("commentCount") ?: 0).toInt(),
            getString("channelId").orEmpty(), getString("channelName").orEmpty(), getString("channelAvatar").orEmpty(), slides
        )
    }

    /** The newest posts (cached for two minutes unless [force]). */
    suspend fun feed(force: Boolean = false): List<Short> {
        val now = System.currentTimeMillis()
        if (!force && cached.isNotEmpty() && now - cachedAt < 120_000L) return cached
        val list = videos.orderBy("ts", Query.Direction.DESCENDING).limit(80).get().await().documents.mapNotNull { it.toShort() }
        cached = list; cachedAt = now
        return list
    }

    fun cachedFeed(): List<Short> = cached

    // ------------------------------------------------------------------ subscriptions

    suspend fun loadFollowing(me: String): Set<String> {
        if (followingFor == me) return following
        following = runCatching { db.collection("users").document(me).collection("following").get().await().documents.map { it.id }.toSet() }.getOrDefault(emptySet())
        followingFor = me
        return following
    }

    fun isFollowing(key: String) = key in following

    suspend fun setFollow(me: String, key: String, on: Boolean): Result<Boolean> = runCatching {
        val ref = db.collection("users").document(me).collection("following").document(key)
        if (on) ref.set(mapOf("ts" to System.currentTimeMillis())).await() else ref.delete().await()
        following = if (on) following + key else following - key
        on
    }

    // -------------------------------------------------------------- ranking / seen

    private fun seenIds(): Set<String> = prefs.getStringSet("seen", emptySet()).orEmpty()

    fun markSeen(id: String) {
        val cur = seenIds()
        if (id in cur) return
        val next = (cur + id).toList().takeLast(400).toSet()
        prefs.edit().putStringSet("seen", next).apply()
    }

    /** "For you": fresh, liked and discussed posts first, the ones from people you follow count double, the seen ones go down. */
    fun recommend(list: List<Short>, now: Long = System.currentTimeMillis()): List<Short> {
        val seen = seenIds()
        return list.sortedByDescending { s ->
            val ageH = ((now - s.ts).coerceAtLeast(0L)) / 3_600_000.0
            var score = (s.likes * 3 + s.comments * 5 + 6) / (ageH + 2.0).pow(1.2)
            if (s.ownerKey in following || s.authorId in following) score *= 2.0
            if (s.id in seen) score *= 0.05
            score
        }
    }

    fun subscribed(list: List<Short>): List<Short> = list.filter { it.ownerKey in following || it.authorId in following }

    fun search(list: List<Short>, query: String): List<Short> {
        val q = query.trim().removePrefix("@").lowercase()
        if (q.isEmpty()) return list
        return list.filter { it.caption.lowercase().contains(q) || it.authorName.lowercase().contains(q) || it.channelName.lowercase().contains(q) }
    }

    // ------------------------------------------------------------------ publishing

    private fun base(me: UserProfile, channel: Chat?, caption: String): MutableMap<String, Any> = mutableMapOf(
        "authorId" to me.uid, "authorName" to me.title, "authorAvatar" to me.avatarUrl,
        "caption" to caption.trim().take(300), "ts" to System.currentTimeMillis(), "likeCount" to 0, "commentCount" to 0,
        "channelId" to (channel?.id ?: ""), "channelName" to (channel?.name ?: ""), "channelAvatar" to (channel?.avatarUrl ?: "")
    )

    private suspend fun save(fields: Map<String, Any>): Short {
        val ref = videos.add(fields).await()
        val s = DocSnapshotLike.toShort(ref.id, fields)
        cached = listOf(s) + cached.filter { it.id != s.id }   // visible at once, without waiting for the next refresh
        return s
    }

    suspend fun publish(me: UserProfile, uri: Uri, caption: String, channel: Chat?, onStage: (String) -> Unit): Result<Unit> = runCatching {
        val info = store.probe(uri)
        require(info.durationSec in 1..61) { "Видео не длиннее 1 минуты" }
        onStage("Сжимаю видео…")
        val p = store.prepare(uri, info)
        try {
            onStage("Загружаю видео…")
            val thumb = store.upload(p.thumb, "thumbs/${me.uid}", "jpg", "image/jpeg")
            val video = store.upload(p.file, "v/${me.uid}", "mp4", "video/mp4")
            save(base(me, channel, caption) + mapOf("url" to video, "thumb" to thumb, "w" to info.width, "h" to info.height, "dur" to info.durationSec))
        } finally { p.file.delete(); p.thumb.delete() }
        Unit
    }

    /** A photo post: up to 10 slides, each a picture, an animation (gif / webp) or a video of at most 15 seconds. */
    suspend fun publishSlides(me: UserProfile, uris: List<Uri>, caption: String, channel: Chat?, onStage: (String) -> Unit): Result<Unit> = runCatching {
        require(uris.isNotEmpty()) { "Выберите хотя бы один слайд" }
        require(uris.size <= 10) { "Не больше 10 слайдов" }
        val slides = ArrayList<Slide>()
        uris.forEachIndexed { i, uri ->
            onStage("Слайд ${i + 1} из ${uris.size}…")
            val mime = context.contentResolver.getType(uri).orEmpty()
            slides += when {
                mime.startsWith("video/") -> uploadVideoSlide(me, uri)
                mime == "image/gif" || mime == "image/webp" -> uploadAnimSlide(me, uri, if (mime == "image/gif") "gif" else "webp", mime)
                else -> uploadImageSlide(me, uri)
            }
        }
        val first = slides.first()
        val cover = if (first.isVideo) first.thumb else first.url
        val doc = base(me, channel, caption) + mapOf(
            "url" to first.url, "thumb" to cover, "w" to 1080, "h" to 1920, "dur" to minOf(60, slides.size * 4),
            "kind" to "slides",
            "slides" to slides.map { mapOf("t" to it.type, "u" to it.url, "th" to it.thumb, "d" to it.dur) }
        )
        save(doc)
        Unit
    }

    private suspend fun uploadVideoSlide(me: UserProfile, uri: Uri): Slide {
        val info = store.probe(uri)
        require(info.durationSec in 1..16) { "Видео в слайде — не длиннее 15 секунд" }
        val p = store.prepare(uri, info)
        return try {
            val thumb = store.upload(p.thumb, "thumbs/${me.uid}", "jpg", "image/jpeg")
            val video = store.upload(p.file, "v/${me.uid}", "mp4", "video/mp4")
            Slide("video", video, thumb, info.durationSec)
        } finally { p.file.delete(); p.thumb.delete() }
    }

    private suspend fun uploadAnimSlide(me: UserProfile, uri: Uri, ext: String, mime: String): Slide = withContext(Dispatchers.IO) {
        val f = File.createTempFile("slide", ".$ext", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            require(f.length() <= 15L * 1024 * 1024) { "Анимация больше 15 МБ" }
            Slide("anim", store.upload(f, "s/${me.uid}", ext, mime))
        } finally { f.delete() }
    }

    private suspend fun uploadImageSlide(me: UserProfile, uri: Uri): Slide = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: error("Не удалось открыть картинку")
        val f = File.createTempFile("slide", ".jpg", context.cacheDir)
        try {
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            Slide("image", store.upload(f, "s/${me.uid}", "jpg", "image/jpeg"))
        } finally { f.delete(); bmp.recycle() }
    }

    // ------------------------------------------------------------------ likes / comments

    suspend fun isLiked(id: String, me: String): Boolean = runCatching { videos.document(id).collection("likes").document(me).get().await().exists() }.getOrDefault(false)

    /** @return the new state of the like. A new like pays Bliss coins to the author (once per person and video). */
    suspend fun toggleLike(id: String, me: String, liked: Boolean, authorId: String): Result<Boolean> = runCatching {
        val v = videos.document(id)
        val b = db.batch()
        if (liked) { b.delete(v.collection("likes").document(me)); b.update(v, "likeCount", FieldValue.increment(-1)) }
        else { b.set(v.collection("likes").document(me), mapOf("ts" to System.currentTimeMillis())); b.update(v, "likeCount", FieldValue.increment(1)) }
        b.commit().await()
        if (!liked) economy.reward("like", id, authorId, me)
        !liked
    }

    suspend fun comments(id: String): List<ShortComment> =
        videos.document(id).collection("comments").orderBy("ts", Query.Direction.DESCENDING).limit(100).get().await().documents.map {
            ShortComment(it.id, it.getString("authorId").orEmpty(), it.getString("authorName").orEmpty(), it.getString("authorAvatar").orEmpty(),
                it.getString("text").orEmpty(), it.getLong("ts") ?: 0L)
        }

    suspend fun addComment(id: String, me: UserProfile, text: String, authorId: String): Result<Unit> = runCatching {
        require(text.isNotBlank()) { "Пустой комментарий" }
        val v = videos.document(id)
        val b = db.batch()
        b.set(v.collection("comments").document(), mapOf(
            "authorId" to me.uid, "authorName" to me.title, "authorAvatar" to me.avatarUrl, "text" to text.trim().take(500), "ts" to System.currentTimeMillis()
        ))
        b.update(v, "commentCount", FieldValue.increment(1))
        b.commit().await()
        economy.reward("comment", id, authorId, me.uid)
        economy.reward("mycomment", id, me.uid, me.uid)
    }

    suspend fun delete(id: String): Result<Unit> = runCatching {
        videos.document(id).delete().await()
        cached = cached.filter { it.id != id }
        Unit
    }
}

/** Builds a [Short] from the fields we have just written (the server has not echoed them back yet). */
private object DocSnapshotLike {
    @Suppress("UNCHECKED_CAST")
    fun toShort(id: String, f: Map<String, Any>): Short {
        val slides = (f["slides"] as? List<Map<String, Any?>>).orEmpty().map {
            Slide(it["t"] as String, it["u"] as String, it["th"] as? String ?: "", (it["d"] as? Number)?.toInt() ?: 0)
        }
        return Short(
            id, f["authorId"] as String, f["authorName"] as String, f["authorAvatar"] as String,
            f["url"] as String, f["thumb"] as? String ?: "", (f["w"] as? Number)?.toInt() ?: 0, (f["h"] as? Number)?.toInt() ?: 0, (f["dur"] as? Number)?.toInt() ?: 0,
            f["caption"] as String, f["ts"] as Long, 0, 0,
            f["channelId"] as? String ?: "", f["channelName"] as? String ?: "", f["channelAvatar"] as? String ?: "", slides
        )
    }
}
