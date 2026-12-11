package com.bliss.blisschat.data.video

import android.content.Context
import android.net.Uri
import com.bliss.blisschat.data.UserProfile
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

/** One short video of the feed. */
data class Short(
    val id: String, val authorId: String, val authorName: String, val authorAvatar: String,
    val url: String, val thumb: String, val w: Int, val h: Int, val dur: Int, val caption: String,
    val ts: Long, val likes: Int, val comments: Int
)

data class ShortComment(val id: String, val authorId: String, val authorName: String, val authorAvatar: String, val text: String, val ts: Long)

/**
 * The TikTok-style feed. videos/{id} holds the links (files live in Supabase); videos/{id}/likes/{uid} marks a like;
 * videos/{id}/comments/{id} are the comments. Counters are kept on the video document.
 */
class ShortsRepository(context: Context) {
    private val db get() = FirebaseFirestore.getInstance()
    private val videos get() = db.collection("videos")
    private val store = VideoStore(context.applicationContext)

    private fun com.google.firebase.firestore.DocumentSnapshot.toShort(): Short? {
        val url = getString("url") ?: return null
        return Short(
            id, getString("authorId").orEmpty(), getString("authorName").orEmpty(), getString("authorAvatar").orEmpty(),
            url, getString("thumb").orEmpty(), (getLong("w") ?: 0).toInt(), (getLong("h") ?: 0).toInt(), (getLong("dur") ?: 0).toInt(),
            getString("caption").orEmpty(), getLong("ts") ?: 0L, (getLong("likeCount") ?: 0).toInt(), (getLong("commentCount") ?: 0).toInt()
        )
    }

    suspend fun latest(limit: Long = 30): List<Short> =
        videos.orderBy("ts", Query.Direction.DESCENDING).limit(limit).get().await().documents.mapNotNull { it.toShort() }

    suspend fun publish(me: UserProfile, uri: Uri, caption: String, onStage: (String) -> Unit): Result<Unit> = runCatching {
        val info = store.probe(uri)
        require(info.durationSec in 1..61) { "Видео не длиннее 1 минуты" }
        onStage("Сжимаю видео…")
        val p = store.prepare(uri, info)
        try {
            onStage("Загружаю видео…")
            val thumb = store.upload(p.thumb, "thumbs/${me.uid}", "jpg", "image/jpeg")
            val video = store.upload(p.file, "v/${me.uid}", "mp4", "video/mp4")
            videos.add(
                mapOf(
                    "authorId" to me.uid, "authorName" to me.title, "authorAvatar" to me.avatarUrl,
                    "url" to video, "thumb" to thumb, "w" to info.width, "h" to info.height, "dur" to info.durationSec,
                    "caption" to caption.trim().take(300), "ts" to System.currentTimeMillis(), "likeCount" to 0, "commentCount" to 0
                )
            ).await()
        } finally { p.file.delete(); p.thumb.delete() }
        Unit
    }

    suspend fun isLiked(id: String, me: String): Boolean = runCatching { videos.document(id).collection("likes").document(me).get().await().exists() }.getOrDefault(false)

    /** @return the new state of the like */
    suspend fun toggleLike(id: String, me: String, liked: Boolean): Result<Boolean> = runCatching {
        val v = videos.document(id)
        val b = db.batch()
        if (liked) { b.delete(v.collection("likes").document(me)); b.update(v, "likeCount", FieldValue.increment(-1)) }
        else { b.set(v.collection("likes").document(me), mapOf("ts" to System.currentTimeMillis())); b.update(v, "likeCount", FieldValue.increment(1)) }
        b.commit().await()
        !liked
    }

    suspend fun comments(id: String): List<ShortComment> =
        videos.document(id).collection("comments").orderBy("ts", Query.Direction.DESCENDING).limit(100).get().await().documents.map {
            ShortComment(it.id, it.getString("authorId").orEmpty(), it.getString("authorName").orEmpty(), it.getString("authorAvatar").orEmpty(),
                it.getString("text").orEmpty(), it.getLong("ts") ?: 0L)
        }

    suspend fun addComment(id: String, me: UserProfile, text: String): Result<Unit> = runCatching {
        require(text.isNotBlank()) { "Пустой комментарий" }
        val v = videos.document(id)
        val b = db.batch()
        b.set(v.collection("comments").document(), mapOf(
            "authorId" to me.uid, "authorName" to me.title, "authorAvatar" to me.avatarUrl, "text" to text.trim().take(500), "ts" to System.currentTimeMillis()
        ))
        b.update(v, "commentCount", FieldValue.increment(1))
        b.commit().await()
    }

    suspend fun delete(id: String): Result<Unit> = runCatching { videos.document(id).delete().await(); Unit }
}
