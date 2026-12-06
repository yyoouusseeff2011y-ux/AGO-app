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

class AgoRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    internal fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

    fun observeMyProfile(uid: String): Flow<UserProfile?> = flow {
        if (uid.isBlank()) {
            emit(null); return@flow
        }
        emitAll(
            db.collection("users").document(uid).snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    else null
                }
        )
    }

    fun observePrivateAccount(uid: String): Flow<PrivateUserAccount?> = flow {
        if (uid.isBlank()) {
            emit(null); return@flow
        }
        emitAll(
            db.collection("users").document(uid).collection("private").document("account").snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(PrivateUserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    else null
                }
        )
    }

    fun observeAllUsers(): Flow<List<UserProfile>> =
        db.collection("users").snapshots().map { snap ->
            snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    fun observeFollowingIds(uid: String): Flow<Set<String>> = flow {
        if (uid.isBlank()) {
            emit(emptySet()); return@flow
        }
        emitAll(
            db.collection("users").document(uid).collection("following").snapshots()
                .map { snap -> snap.documents.map { it.id }.toSet() }
        )
    }

    suspend fun getUserProfile(uid: String): Result<UserProfile?> {
        val path = "users/$uid"
        return try {
            requireUserId()
            val snap = db.collection("users").document(uid).get().await()
            val profile = if (snap.exists()) {
                snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun isUsernameAvailable(rawUsername: String, currentUid: String): Boolean {
        val clean = rawUsername.trim().lowercase()
        if (!clean.matches(Regex("^[a-z0-9_.]{3,30}$"))) return false
        return try {
            val doc = db.collection("usernames").document(clean).get().await()
            !doc.exists() || doc.getString("userId") == currentUid
        } catch (_: Exception) {
            false
        }
    }

    suspend fun saveUserProfile(
        fullName: String,
        rawUsername: String,
        bio: String,
        photoBase64: String,
        oldUsername: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val cleanName = fullName.trim().take(80)
            val cleanUsername = rawUsername.trim().lowercase()
            require(cleanName.isNotBlank()) { "Full name is required" }
            require(cleanUsername.matches(Regex("^[a-z0-9_.]{3,30}$"))) { "Username must be 3-30 lowercase chars (a-z, 0-9, _, .)" }

            val usernameRef = db.collection("usernames").document(cleanUsername)
            val existingUsernameSnap = usernameRef.get().await()
            if (existingUsernameSnap.exists() && existingUsernameSnap.getString("userId") != uid) {
                return Result.failure(IllegalArgumentException("Username is already taken"))
            }

            val userRef = db.collection("users").document(uid)
            val existingUser = userRef.get().await()
            val batch = db.batch()

            if (!existingUsernameSnap.exists()) {
                batch.set(
                    usernameRef,
                    mapOf(
                        "userId" to uid,
                        "username" to cleanUsername,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            if (!oldUsername.isNullOrBlank() && oldUsername != cleanUsername) {
                val oldRef = db.collection("usernames").document(oldUsername.lowercase())
                val oldSnap = oldRef.get().await()
                if (oldSnap.exists() && oldSnap.getString("userId") == uid) {
                    batch.delete(oldRef)
                }
            }

            if (existingUser.exists()) {
                batch.update(
                    userRef,
                    mapOf(
                        "fullName" to cleanName,
                        "username" to cleanUsername,
                        "bio" to bio.trim().take(240),
                        "photoBase64" to photoBase64,
                        "online" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    userRef,
                    mapOf(
                        "userId" to uid,
                        "fullName" to cleanName,
                        "username" to cleanUsername,
                        "bio" to bio.trim().take(240),
                        "photoBase64" to photoBase64,
                        "privateAccount" to false,
                        "online" to true,
                        "followersCount" to 0L,
                        "followingCount" to 0L,
                        "postsCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val privateRef = userRef.collection("private").document("account")
                batch.set(
                    privateRef,
                    mapOf(
                        "userId" to uid,
                        "email" to (auth.currentUser?.email ?: ""),
                        "savedPostIds" to emptyList<String>(),
                        "blockedUids" to emptyList<String>(),
                        "soundEnabled" to true,
                        "notificationsEnabled" to true,
                        "darkMode" to false,
                        "languageCode" to "en",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun setOnlineStatus(online: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(mapOf("online" to online, "updatedAt" to FieldValue.serverTimestamp())).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun toggleFollow(targetUserId: String, currentlyFollowing: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            require(targetUserId.isNotBlank() && targetUserId != uid)
            val myFollowingRef = db.collection("users").document(uid).collection("following").document(targetUserId)
            val targetFollowerRef = db.collection("users").document(targetUserId).collection("followers").document(uid)
            val myProfileRef = db.collection("users").document(uid)
            val targetProfileRef = db.collection("users").document(targetUserId)

            val batch = db.batch()
            if (currentlyFollowing) {
                batch.delete(myFollowingRef)
                batch.delete(targetFollowerRef)
                batch.update(myProfileRef, mapOf("followingCount" to FieldValue.increment(-1), "updatedAt" to FieldValue.serverTimestamp()))
                batch.update(targetProfileRef, mapOf("followersCount" to FieldValue.increment(-1), "updatedAt" to FieldValue.serverTimestamp()))
            } else {
                val now = FieldValue.serverTimestamp()
                batch.set(myFollowingRef, mapOf("userId" to uid, "targetUserId" to targetUserId, "createdAt" to now))
                batch.set(targetFollowerRef, mapOf("userId" to uid, "targetUserId" to targetUserId, "createdAt" to now))
                batch.update(myProfileRef, mapOf("followingCount" to FieldValue.increment(1), "updatedAt" to now))
                batch.update(targetProfileRef, mapOf("followersCount" to FieldValue.increment(1), "updatedAt" to now))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$targetUserId/followers")
            Result.failure(e)
        }
    }

    suspend fun updatePrivateSettings(
        soundEnabled: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        darkMode: Boolean? = null,
        languageCode: String? = null,
        privateAccount: Boolean? = null
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val privateMap = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            soundEnabled?.let { privateMap["soundEnabled"] = it }
            notificationsEnabled?.let { privateMap["notificationsEnabled"] = it }
            darkMode?.let { privateMap["darkMode"] = it }
            languageCode?.let { privateMap["languageCode"] = it }

            val batch = db.batch()
            val privateRef = db.collection("users").document(uid).collection("private").document("account")
            if (privateMap.size > 1) {
                batch.update(privateRef, privateMap)
            }
            privateAccount?.let {
                batch.update(db.collection("users").document(uid), mapOf("privateAccount" to it, "updatedAt" to FieldValue.serverTimestamp()))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/private")
            Result.failure(e)
        }
    }

    suspend fun toggleBlockUser(targetUid: String, currentBlocked: List<String>): Result<Unit> {
        return try {
            val uid = requireUserId()
            val updated = if (targetUid in currentBlocked) currentBlocked - targetUid else (currentBlocked + targetUid).distinct()
            db.collection("users").document(uid).collection("private").document("account")
                .update(mapOf("blockedUids" to updated, "updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/private/account")
            Result.failure(e)
        }
    }

    suspend fun toggleSavePost(postId: String, currentSaved: List<String>): Result<Unit> {
        return try {
            val uid = requireUserId()
            val updated = if (postId in currentSaved) currentSaved - postId else (listOf(postId) + currentSaved).distinct()
            db.collection("users").document(uid).collection("private").document("account")
                .update(mapOf("savedPostIds" to updated, "updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/private/account")
            Result.failure(e)
        }
    }

    // --- POSTS ---

    fun observePosts(): Flow<List<Post>> =
        db.collection("posts")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(Post::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    fun observeLikedPostIds(uid: String): Flow<Set<String>> = flow {
        if (uid.isBlank()) {
            emit(emptySet()); return@flow
        }
        // Lightweight per-user liked marker check via posts; kept reactive through collection check
        emitAll(
            db.collection("posts").orderBy("createdAt", Query.Direction.DESCENDING).limit(80).snapshots()
                .map { snap ->
                    val liked = mutableSetOf<String>()
                    for (doc in snap.documents) {
                        val likeDoc = doc.reference.collection("likes").document(uid).get().await()
                        if (likeDoc.exists()) liked.add(doc.id)
                    }
                    liked
                }
        )
    }

    suspend fun createPost(
        author: UserProfile,
        mediaType: String,
        mediaBase64: String,
        chunks: List<String>,
        filterName: String,
        caption: String,
        durationSeconds: Long,
        onProgress: (Float) -> Unit = {}
    ): Result<String> {
        val postId = UUID.randomUUID().toString().replace("-", "").take(20)
        val path = "posts/$postId"
        return try {
            val uid = requireUserId()
            onProgress(0.1f)
            val postPayload = mapOf(
                "authorId" to uid,
                "authorName" to author.fullName.take(80),
                "authorUsername" to author.username.take(30),
                "authorPhotoBase64" to author.photoBase64,
                "mediaType" to mediaType,
                "mediaBase64" to mediaBase64,
                "hasChunks" to chunks.isNotEmpty(),
                "chunkCount" to chunks.size.toLong(),
                "filterName" to filterName.take(40),
                "caption" to caption.trim().take(1000),
                "durationSeconds" to durationSeconds.coerceIn(0L, 60L),
                "likesCount" to 0L,
                "commentsCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("posts").document(postId).set(postPayload).await()
            if (chunks.isNotEmpty()) {
                chunks.forEachIndexed { idx, chunkData ->
                    db.collection("posts").document(postId).collection("chunks").document("chunk_$idx")
                        .set(
                            mapOf(
                                "ownerId" to uid,
                                "index" to idx.toLong(),
                                "data" to chunkData,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    onProgress(0.15f + 0.8f * ((idx + 1f) / chunks.size))
                }
            }
            db.collection("users").document(uid).update(
                mapOf("postsCount" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            onProgress(1f)
            Result.success(postId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun togglePostLike(postId: String, currentlyLiked: Boolean): Result<Unit> {
        val path = "posts/$postId"
        return try {
            val uid = requireUserId()
            val postRef = db.collection("posts").document(postId)
            val likeRef = postRef.collection("likes").document(uid)
            val batch = db.batch()
            if (currentlyLiked) {
                batch.delete(likeRef)
                batch.update(postRef, mapOf("likesCount" to FieldValue.increment(-1), "updatedAt" to FieldValue.serverTimestamp()))
            } else {
                batch.set(likeRef, mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp()))
                batch.update(postRef, mapOf("likesCount" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp()))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeComments(postId: String): Flow<List<Comment>> =
        db.collection("posts").document(postId).collection("comments")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(Comment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    suspend fun addComment(postId: String, author: UserProfile, text: String, parentCommentId: String = ""): Result<Unit> {
        val path = "posts/$postId/comments"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(500)
            require(cleanText.isNotBlank()) { "Comment cannot be empty" }
            val commentRef = db.collection("posts").document(postId).collection("comments").document()
            val postRef = db.collection("posts").document(postId)
            val batch = db.batch()
            batch.set(
                commentRef,
                mapOf(
                    "authorId" to uid,
                    "authorName" to author.fullName.take(80),
                    "authorUsername" to author.username.take(30),
                    "authorPhotoBase64" to author.photoBase64,
                    "text" to cleanText,
                    "parentCommentId" to parentCommentId,
                    "likesCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(postRef, mapOf("commentsCount" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp()))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleCommentLike(postId: String, commentId: String): Result<Unit> {
        val path = "posts/$postId/comments/$commentId"
        return try {
            val uid = requireUserId()
            val commentRef = db.collection("posts").document(postId).collection("comments").document(commentId)
            val likeRef = commentRef.collection("likes").document(uid)
            val existing = likeRef.get().await()
            val batch = db.batch()
            if (existing.exists()) {
                batch.delete(likeRef)
                batch.update(commentRef, mapOf("likesCount" to FieldValue.increment(-1), "updatedAt" to FieldValue.serverTimestamp()))
            } else {
                batch.set(likeRef, mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp()))
                batch.update(commentRef, mapOf("likesCount" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp()))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun loadPostChunksBase64(postId: String): Result<String> {
        val path = "posts/$postId/chunks"
        return try {
            requireUserId()
            val snap = db.collection("posts").document(postId).collection("chunks")
                .orderBy("index", Query.Direction.ASCENDING)
                .get().await()
            val combined = snap.documents.joinToString("") { it.getString("data") ?: "" }
            Result.success(combined)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    // --- STORIES ---

    fun observeStories(): Flow<List<Story>> =
        db.collection("stories")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(Story::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    suspend fun createStory(
        author: UserProfile,
        mediaType: String,
        mediaBase64: String,
        chunks: List<String>,
        filterName: String,
        musicTitle: String,
        musicVolume: Double,
        playbackSpeed: Double,
        overlayJson: String,
        pollQuestion: String,
        pollOptionA: String,
        pollOptionB: String,
        questionPrompt: String,
        highlightTitle: String
    ): Result<String> {
        val storyId = UUID.randomUUID().toString().replace("-", "").take(20)
        val path = "stories/$storyId"
        return try {
            val uid = requireUserId()
            val expiresAtMs = System.currentTimeMillis() + 86_400_000L
            db.collection("stories").document(storyId).set(
                mapOf(
                    "authorId" to uid,
                    "authorName" to author.fullName.take(80),
                    "authorUsername" to author.username.take(30),
                    "authorPhotoBase64" to author.photoBase64,
                    "mediaType" to mediaType,
                    "mediaBase64" to mediaBase64,
                    "hasChunks" to chunks.isNotEmpty(),
                    "chunkCount" to chunks.size.toLong(),
                    "filterName" to filterName.take(40),
                    "musicTitle" to musicTitle.take(120),
                    "musicVolume" to musicVolume.coerceIn(0.0, 1.0),
                    "playbackSpeed" to playbackSpeed.coerceIn(0.25, 4.0),
                    "overlayJson" to overlayJson.take(100_000),
                    "pollQuestion" to pollQuestion.take(120),
                    "pollOptionA" to pollOptionA.take(60),
                    "pollOptionB" to pollOptionB.take(60),
                    "pollVotesA" to 0L,
                    "pollVotesB" to 0L,
                    "questionPrompt" to questionPrompt.take(120),
                    "highlightTitle" to highlightTitle.take(40),
                    "viewersCount" to 0L,
                    "expiresAtMs" to expiresAtMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            chunks.forEachIndexed { idx, chunkData ->
                db.collection("stories").document(storyId).collection("chunks").document("chunk_$idx")
                    .set(
                        mapOf(
                            "ownerId" to uid,
                            "index" to idx.toLong(),
                            "data" to chunkData,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            Result.success(storyId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markStoryViewed(storyId: String, viewer: UserProfile): Result<Unit> {
        val path = "stories/$storyId/views/${viewer.userId}"
        return try {
            val uid = requireUserId()
            val storyRef = db.collection("stories").document(storyId)
            val viewRef = storyRef.collection("views").document(uid)
            val snap = viewRef.get().await()
            if (!snap.exists()) {
                val batch = db.batch()
                batch.set(
                    viewRef,
                    mapOf(
                        "viewerId" to uid,
                        "viewerName" to viewer.fullName.take(80),
                        "viewerUsername" to viewer.username.take(30),
                        "viewerPhotoBase64" to viewer.photoBase64,
                        "reactedHeart" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(storyRef, mapOf("viewersCount" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp()))
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun reactStoryHeart(storyId: String, viewer: UserProfile): Result<Unit> {
        val path = "stories/$storyId/views/${viewer.userId}"
        return try {
            val uid = requireUserId()
            val viewRef = db.collection("stories").document(storyId).collection("views").document(uid)
            val snap = viewRef.get().await()
            if (snap.exists()) {
                viewRef.update(mapOf("reactedHeart" to true)).await()
            } else {
                viewRef.set(
                    mapOf(
                        "viewerId" to uid,
                        "viewerName" to viewer.fullName.take(80),
                        "viewerUsername" to viewer.username.take(30),
                        "viewerPhotoBase64" to viewer.photoBase64,
                        "reactedHeart" to true,
                        "createdAt" to FieldValue.serverTimestamp()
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

    suspend fun voteStoryPoll(storyId: String, optionA: Boolean): Result<Unit> {
        val path = "stories/$storyId"
        return try {
            requireUserId()
            val field = if (optionA) "pollVotesA" else "pollVotesB"
            db.collection("stories").document(storyId)
                .update(mapOf(field to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun answerStoryQuestion(storyId: String, responder: UserProfile, answer: String): Result<Unit> {
        val path = "stories/$storyId/responses"
        return try {
            val uid = requireUserId()
            val clean = answer.trim().take(300)
            require(clean.isNotBlank())
            db.collection("stories").document(storyId).collection("responses").document()
                .set(
                    mapOf(
                        "responderId" to uid,
                        "responderName" to responder.fullName.take(80),
                        "text" to clean,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeStoryViewers(storyId: String): Flow<List<StoryView>> =
        db.collection("stories").document(storyId).collection("views")
            .snapshots()
            .map { snap -> snap.toObjects(StoryView::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    fun observeStoryResponses(storyId: String): Flow<List<StoryResponse>> =
        db.collection("stories").document(storyId).collection("responses")
            .snapshots()
            .map { snap -> snap.toObjects(StoryResponse::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    suspend fun loadStoryChunksBase64(storyId: String): Result<String> {
        val path = "stories/$storyId/chunks"
        return try {
            requireUserId()
            val snap = db.collection("stories").document(storyId).collection("chunks")
                .orderBy("index", Query.Direction.ASCENDING)
                .get().await()
            Result.success(snap.documents.joinToString("") { it.getString("data") ?: "" })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }
}
