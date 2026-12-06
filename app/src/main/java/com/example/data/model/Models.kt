package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val username: String = "",
    val bio: String = "",
    val photoBase64: String = "",
    val privateAccount: Boolean = false,
    val online: Boolean = true,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val postsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PrivateUserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val savedPostIds: List<String> = emptyList(),
    val blockedUids: List<String> = emptyList(),
    val soundEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val darkMode: Boolean = false,
    val languageCode: String = "en",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Post(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorUsername: String = "",
    val authorPhotoBase64: String = "",
    val mediaType: String = "PHOTO",
    val mediaBase64: String = "",
    val hasChunks: Boolean = false,
    val chunkCount: Long = 0L,
    val filterName: String = "Original",
    val caption: String = "",
    val durationSeconds: Long = 0L,
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Comment(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorUsername: String = "",
    val authorPhotoBase64: String = "",
    val text: String = "",
    val parentCommentId: String = "",
    val likesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Story(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorUsername: String = "",
    val authorPhotoBase64: String = "",
    val mediaType: String = "PHOTO",
    val mediaBase64: String = "",
    val hasChunks: Boolean = false,
    val chunkCount: Long = 0L,
    val filterName: String = "Original",
    val musicTitle: String = "",
    val musicVolume: Double = 1.0,
    val playbackSpeed: Double = 1.0,
    val overlayJson: String = "[]",
    val pollQuestion: String = "",
    val pollOptionA: String = "",
    val pollOptionB: String = "",
    val pollVotesA: Long = 0L,
    val pollVotesB: Long = 0L,
    val questionPrompt: String = "",
    val highlightTitle: String = "",
    val viewersCount: Long = 0L,
    val expiresAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StoryView(
    @DocumentId val id: String = "",
    val viewerId: String = "",
    val viewerName: String = "",
    val viewerUsername: String = "",
    val viewerPhotoBase64: String = "",
    val reactedHeart: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StoryResponse(
    @DocumentId val id: String = "",
    val responderId: String = "",
    val responderName: String = "",
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val chatType: String = "DIRECT",
    val title: String = "",
    val photoBase64: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val mutedByUids: List<String> = emptyList(),
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    val unreadCounts: Map<String, Long> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val memberUids: List<String> = emptyList(),
    val senderId: String = "",
    val senderName: String = "",
    val senderPhotoBase64: String = "",
    val messageType: String = "TEXT",
    val text: String = "",
    val mediaBase64: String = "",
    val hasChunks: Boolean = false,
    val chunkCount: Long = 0L,
    val fileName: String = "",
    val durationMs: Long = 0L,
    val waveform: String = "",
    val sharedPostId: String = "",
    val sharedPostPreviewBase64: String = "",
    val sharedPostAuthor: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val callerPhotoBase64: String = "",
    val participantUids: List<String> = emptyList(),
    val chatId: String = "",
    val videoCall: Boolean = false,
    val status: String = "RINGING",
    val offerSdp: String = "",
    val answerSdp: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class IceCandidatePayload(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val participantUids: List<String> = emptyList(),
    val sdpMid: String = "",
    val sdpMLineIndex: Long = 0L,
    val candidate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LiveStream(
    @DocumentId val id: String = "",
    val hostId: String = "",
    val hostName: String = "",
    val hostUsername: String = "",
    val hostPhotoBase64: String = "",
    val title: String = "",
    val status: String = "LIVE",
    val viewerCount: Long = 1L,
    val heartsCount: Long = 0L,
    val coHostIds: List<String> = emptyList(),
    val invitedFriendIds: List<String> = emptyList(),
    val offerSdp: String = "",
    val answerSdp: String = "",
    val previewFrameBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LiveComment(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorPhotoBase64: String = "",
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
