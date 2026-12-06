package com.example.data.firestore

import android.content.Context
import com.example.R
import com.example.data.model.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class AgoSocialRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

    // --- CHATS & GROUPS ---

    fun observeChats(uid: String): Flow<List<ChatThread>> = flow {
        if (uid.isBlank()) {
            emit(emptyList()); return@flow
        }
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
        )
    }

    suspend fun openOrCreateDirectChat(friendUid: String): Result<String> {
        return try {
            val uid = requireUserId()
            require(friendUid.isNotBlank())
            val members = listOf(uid, friendUid).distinct().sorted()
            val chatId = members.joinToString("_")
            val chatRef = db.collection("chats").document(chatId)
            val snap = chatRef.get().await()
            if (!snap.exists()) {
                chatRef.set(
                    mapOf(
                        "chatType" to "DIRECT",
                        "title" to "",
                        "photoBase64" to "",
                        "memberUids" to members,
                        "adminUids" to members,
                        "mutedByUids" to emptyList<String>(),
                        "lastMessageText" to "",
                        "lastMessageSenderId" to "",
                        "unreadCounts" to members.associateWith { 0L },
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "chats")
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(title: String, photoBase64: String, friendUids: List<String>): Result<String> {
        val chatId = "grp_" + UUID.randomUUID().toString().replace("-", "").take(16)
        return try {
            val uid = requireUserId()
            val members = (listOf(uid) + friendUids).distinct().take(100)
            db.collection("chats").document(chatId).set(
                mapOf(
                    "chatType" to "GROUP",
                    "title" to title.trim().ifBlank { "AGO Group" }.take(80),
                    "photoBase64" to photoBase64,
                    "memberUids" to members,
                    "adminUids" to listOf(uid),
                    "mutedByUids" to emptyList<String>(),
                    "lastMessageText" to "Group created",
                    "lastMessageSenderId" to uid,
                    "unreadCounts" to members.associateWith { if (it == uid) 0L else 1L },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    fun observeMessages(chatId: String, uid: String): Flow<List<ChatMessage>> = flow {
        if (chatId.isBlank() || uid.isBlank()) {
            emit(emptyList()); return@flow
        }
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
        )
    }

    suspend fun sendMessage(
        chat: ChatThread,
        sender: UserProfile,
        messageType: String,
        text: String = "",
        mediaBase64: String = "",
        chunks: List<String> = emptyList(),
        fileName: String = "",
        durationMs: Long = 0L,
        waveform: String = "",
        sharedPostId: String = "",
        sharedPostPreviewBase64: String = "",
        sharedPostAuthor: String = "",
        onProgress: (Float) -> Unit = {}
    ): Result<Unit> {
        val msgId = UUID.randomUUID().toString().replace("-", "").take(20)
        val path = "chats/${chat.id}/messages/$msgId"
        return try {
            val uid = requireUserId()
            onProgress(0.1f)
            val msgRef = db.collection("chats").document(chat.id).collection("messages").document(msgId)
            msgRef.set(
                mapOf(
                    "chatId" to chat.id,
                    "memberUids" to chat.memberUids,
                    "senderId" to uid,
                    "senderName" to sender.fullName.take(80),
                    "senderPhotoBase64" to sender.photoBase64,
                    "messageType" to messageType,
                    "text" to text.take(2000),
                    "mediaBase64" to mediaBase64,
                    "hasChunks" to chunks.isNotEmpty(),
                    "chunkCount" to chunks.size.toLong(),
                    "fileName" to fileName.take(120),
                    "durationMs" to durationMs.coerceIn(0L, 300_000L),
                    "waveform" to waveform.take(500),
                    "sharedPostId" to sharedPostId,
                    "sharedPostPreviewBase64" to sharedPostPreviewBase64,
                    "sharedPostAuthor" to sharedPostAuthor.take(80),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            chunks.forEachIndexed { idx, chunkData ->
                msgRef.collection("chunks").document("chunk_$idx").set(
                    mapOf(
                        "ownerId" to uid,
                        "index" to idx.toLong(),
                        "data" to chunkData,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                onProgress(0.15f + 0.8f * ((idx + 1f) / chunks.size))
            }

            val preview = when (messageType) {
                "TEXT", "STORY_REPLY" -> text.take(120)
                "PHOTO" -> "Photo"
                "VIDEO" -> "Video"
                "VOICE" -> "Voice message"
                "FILE" -> fileName.ifBlank { "File" }
                "STICKER" -> text.ifBlank { "Sticker" }
                "POST_SHARE" -> "Shared a post"
                else -> "Message"
            }
            val newUnread = chat.memberUids.associateWith { memberUid ->
                if (memberUid == uid) 0L else (chat.unreadCounts[memberUid] ?: 0L) + 1L
            }
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "lastMessageText" to preview,
                    "lastMessageSenderId" to uid,
                    "unreadCounts" to newUnread,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            onProgress(1f)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markChatRead(chat: ChatThread): Result<Unit> {
        return try {
            val uid = requireUserId()
            if ((chat.unreadCounts[uid] ?: 0L) == 0L) return Result.success(Unit)
            val updated = chat.unreadCounts.toMutableMap().apply { this[uid] = 0L }
            db.collection("chats").document(chat.id).update(
                mapOf("unreadCounts" to updated, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleMuteChat(chat: ChatThread): Result<Unit> {
        return try {
            val uid = requireUserId()
            val muted = if (uid in chat.mutedByUids) chat.mutedByUids - uid else (chat.mutedByUids + uid).distinct()
            db.collection("chats").document(chat.id).update(
                mapOf("mutedByUids" to muted, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun updateGroupMembers(
        chat: ChatThread,
        newMembers: List<String>,
        newAdmins: List<String>,
        newTitle: String = chat.title
    ): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "title" to newTitle.take(80),
                    "memberUids" to newMembers.distinct().take(100),
                    "adminUids" to newAdmins.distinct().take(50),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun leaveGroup(chat: ChatThread): Result<Unit> {
        return try {
            val uid = requireUserId()
            val newMembers = chat.memberUids.filter { it != uid }
            val newAdmins = chat.adminUids.filter { it != uid }.ifEmpty { listOfNotNull(newMembers.firstOrNull()) }
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "memberUids" to newMembers,
                    "adminUids" to newAdmins,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun deleteGroup(chatId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chatId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun loadChatMessageChunksBase64(chatId: String, messageId: String): Result<String> {
        return try {
            requireUserId()
            val snap = db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .collection("chunks")
                .orderBy("index", Query.Direction.ASCENDING)
                .get().await()
            Result.success(snap.documents.joinToString("") { it.getString("data") ?: "" })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "chats/$chatId/messages/$messageId/chunks")
            Result.failure(e)
        }
    }

    // --- CALLS (WebRTC Signaling + History) ---

    fun observeUserCalls(uid: String): Flow<List<CallSession>> = flow {
        if (uid.isBlank()) {
            emit(emptyList()); return@flow
        }
        emitAll(
            db.collection("calls")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
        )
    }

    suspend fun startCall(
        caller: UserProfile,
        participantUids: List<String>,
        chatId: String,
        videoCall: Boolean,
        offerSdp: String
    ): Result<String> {
        val callId = "call_" + UUID.randomUUID().toString().replace("-", "").take(16)
        return try {
            val uid = requireUserId()
            val allParticipants = (listOf(uid) + participantUids).distinct().take(21)
            db.collection("calls").document(callId).set(
                mapOf(
                    "callerId" to uid,
                    "callerName" to caller.fullName.take(80),
                    "callerPhotoBase64" to caller.photoBase64,
                    "participantUids" to allParticipants,
                    "chatId" to chatId,
                    "videoCall" to videoCall,
                    "status" to "RINGING",
                    "offerSdp" to offerSdp.take(30_000),
                    "answerSdp" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(callId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "calls/$callId")
            Result.failure(e)
        }
    }

    suspend fun updateCallSignaling(
        callId: String,
        status: String,
        answerSdp: String? = null,
        offerSdp: String? = null
    ): Result<Unit> {
        return try {
            requireUserId()
            val payload = mutableMapOf<String, Any>(
                "status" to status,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            answerSdp?.let { payload["answerSdp"] = it.take(30_000) }
            offerSdp?.let { payload["offerSdp"] = it.take(30_000) }
            db.collection("calls").document(callId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "calls/$callId")
            Result.failure(e)
        }
    }

    fun observeCallIceCandidates(callId: String, uid: String): Flow<List<IceCandidatePayload>> = flow {
        if (callId.isBlank() || uid.isBlank()) {
            emit(emptyList()); return@flow
        }
        emitAll(
            db.collection("calls").document(callId).collection("candidates")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap -> snap.toObjects(IceCandidatePayload::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        )
    }

    suspend fun sendCallIceCandidate(
        callId: String,
        participantUids: List<String>,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("calls").document(callId).collection("candidates").document().set(
                mapOf(
                    "senderId" to uid,
                    "participantUids" to participantUids,
                    "sdpMid" to sdpMid,
                    "sdpMLineIndex" to sdpMLineIndex.toLong(),
                    "candidate" to candidate.take(4000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "calls/$callId/candidates")
            Result.failure(e)
        }
    }

    // --- LIVE STREAMS ---

    fun observeActiveLives(): Flow<List<LiveStream>> =
        db.collection("lives")
            .snapshots()
            .map { snap ->
                snap.toObjects(LiveStream::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.status == "LIVE" }
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }

    suspend fun startLiveStream(host: UserProfile, title: String, offerSdp: String): Result<String> {
        val liveId = "live_" + UUID.randomUUID().toString().replace("-", "").take(16)
        return try {
            val uid = requireUserId()
            db.collection("lives").document(liveId).set(
                mapOf(
                    "hostId" to uid,
                    "hostName" to host.fullName.take(80),
                    "hostUsername" to host.username.take(30),
                    "hostPhotoBase64" to host.photoBase64,
                    "title" to title.trim().ifBlank { "${host.fullName} is Live" }.take(120),
                    "status" to "LIVE",
                    "viewerCount" to 1L,
                    "heartsCount" to 0L,
                    "coHostIds" to emptyList<String>(),
                    "invitedFriendIds" to emptyList<String>(),
                    "offerSdp" to offerSdp.take(30_000),
                    "answerSdp" to "",
                    "previewFrameBase64" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(liveId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "lives/$liveId")
            Result.failure(e)
        }
    }

    suspend fun updateLivePreviewFrame(liveId: String, frameBase64: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("lives").document(liveId).update(
                mapOf("previewFrameBase64" to frameBase64, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendLiveHeart(liveId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("lives").document(liveId).update(
                mapOf("heartsCount" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "lives/$liveId")
            Result.failure(e)
        }
    }

    suspend fun joinLiveViewer(liveId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("lives").document(liveId).update(
                mapOf("viewerCount" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inviteToLive(liveId: String, friendUid: String, currentInvited: List<String>): Result<Unit> {
        return try {
            requireUserId()
            db.collection("lives").document(liveId).update(
                mapOf("invitedFriendIds" to (currentInvited + friendUid).distinct().take(20), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "lives/$liveId")
            Result.failure(e)
        }
    }

    suspend fun joinAsCoHost(liveId: String, currentCoHosts: List<String>): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("lives").document(liveId).update(
                mapOf("coHostIds" to (currentCoHosts + uid).distinct().take(4), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "lives/$liveId")
            Result.failure(e)
        }
    }

    suspend fun endLiveStream(liveId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("lives").document(liveId).update(
                mapOf("status" to "ENDED", "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "lives/$liveId")
            Result.failure(e)
        }
    }

    fun observeLiveComments(liveId: String): Flow<List<LiveComment>> =
        db.collection("lives").document(liveId).collection("comments")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(LiveComment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    suspend fun sendLiveComment(liveId: String, author: UserProfile, text: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            val clean = text.trim().take(300)
            require(clean.isNotBlank())
            db.collection("lives").document(liveId).collection("comments").document().set(
                mapOf(
                    "authorId" to uid,
                    "authorName" to author.fullName.take(80),
                    "authorPhotoBase64" to author.photoBase64,
                    "text" to clean,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "lives/$liveId/comments")
            Result.failure(e)
        }
    }
}
