package com.example.firebase

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.model.StudioProject
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class CloudProjectDoc(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val genre: String = "",
    val bpm: Long = 124L,
    val scaleType: String = "HIJAZ",
    val trackCount: Long = 0L,
    val totalTrackedSeconds: Long = 0L,
    val completedTasks: Long = 0L,
    val totalTasks: Long = 0L,
    val notesSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessageDoc(
    @DocumentId val id: String = "",
    val projectId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    val barTag: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GeminiMessageDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val mode: String = "CHAT",
    val text: String = "",
    val melodyNotesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

class CloudSyncRepository(private val db: FirebaseFirestore) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول عبر Google للوصول إلى السحابة.")

    suspend fun ensureUserProfile(themeVariant: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val displayName = (auth.currentUser?.displayName?.ifBlank { "Blossom Producer" } ?: "Blossom Producer").take(80)
            val email = auth.currentUser?.email?.take(120)
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "themeVariant" to themeVariant,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to displayName,
                        "themeVariant" to themeVariant,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeCloudProjects(): Flow<List<CloudProjectDoc>> = flow {
        val uid = requireUserId()
        val path = "projects"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap -> snap.toObjects(CloudProjectDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncProject(project: StudioProject): Result<String> {
        var docPath = "projects"
        return try {
            val uid = requireUserId()
            val safeId = project.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
            val docRef = db.collection("projects").document(safeId)
            docPath = docRef.path
            val existing = docRef.get().await()
            val summary = "Tracks: ${project.tracks.joinToString(", ") { it.name }}".take(1900)
            if (!existing.exists()) {
                val payload = mapOf(
                    "ownerId" to uid,
                    "memberUids" to listOf(uid),
                    "title" to project.title.ifBlank { "Untitled" }.take(100),
                    "genre" to project.genre.take(50),
                    "bpm" to project.bpm.coerceIn(40, 240).toLong(),
                    "scaleType" to project.scaleType.name,
                    "trackCount" to project.tracks.size.coerceIn(0, 64).toLong(),
                    "totalTrackedSeconds" to project.totalTrackedSeconds.coerceAtLeast(0L),
                    "completedTasks" to project.tasks.count { it.completed }.toLong(),
                    "totalTasks" to project.tasks.size.toLong(),
                    "notesSummary" to summary,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "title" to project.title.ifBlank { "Untitled" }.take(100),
                        "genre" to project.genre.take(50),
                        "bpm" to project.bpm.coerceIn(40, 240).toLong(),
                        "scaleType" to project.scaleType.name,
                        "trackCount" to project.tracks.size.coerceIn(0, 64).toLong(),
                        "totalTrackedSeconds" to project.totalTrackedSeconds.coerceAtLeast(0L),
                        "completedTasks" to project.tasks.count { it.completed }.toLong(),
                        "totalTasks" to project.tasks.size.toLong(),
                        "notesSummary" to summary,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(safeId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeChatMessages(projectId: String): Flow<List<ChatMessageDoc>> = flow {
        val uid = requireUserId()
        val safeId = projectId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
        val path = "projects/$safeId/messages"
        emitAll(
            db.collection("projects").document(safeId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun sendChatMessage(projectId: String, text: String, barTag: String? = null): Result<Unit> {
        var docPath = "projects/$projectId/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim()
            require(cleanText.isNotEmpty() && cleanText.length <= 2000) { "الرسالة فارغة أو طويلة جداً." }
            val safeProj = projectId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
            val parentSnap = db.collection("projects").document(safeProj).get().await()
            val members = (parentSnap.get("memberUids") as? List<*>)
                ?.filterIsInstance<String>()
                ?.takeIf { uid in it }
                ?: throw IllegalStateException("زامن المشروع للسحابة أولاً لتفعيل الدردشة.")
            val senderName = (auth.currentUser?.displayName?.ifBlank { "Producer" } ?: "Producer").take(80)
            val msgRef = db.collection("projects").document(safeProj).collection("messages").document()
            docPath = msgRef.path
            val payload = mapOf(
                "projectId" to safeProj,
                "senderUid" to uid,
                "senderName" to senderName,
                "memberUids" to members,
                "text" to cleanText,
                "barTag" to barTag?.take(24),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            msgRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun observeGeminiMessages(): Flow<List<GeminiMessageDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/geminiMessages"
        emitAll(
            db.collection("users").document(uid).collection("geminiMessages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(GeminiMessageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveGeminiMessage(role: String, mode: String, text: String, melodyNotesCount: Int = 0): Result<Unit> {
        var docPath = "users/unauth/geminiMessages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(7900)
            if (cleanText.isEmpty()) return Result.success(Unit)
            val docRef = db.collection("users").document(uid).collection("geminiMessages").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "role" to role,
                "mode" to mode,
                "text" to cleanText,
                "melodyNotesCount" to melodyNotesCount.coerceIn(0, 128).toLong(),
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
