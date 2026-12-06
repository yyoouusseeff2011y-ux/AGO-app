package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.firestore.UiState
import com.example.data.model.*
import com.example.localization.LocalAgoStrings
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.AgoFilters
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun HomeFeedScreen(
    vm: AgoViewModel,
    myProfile: UserProfile,
    onOpenUserProfile: (String) -> Unit,
    onOpenStoryStudio: () -> Unit,
    onOpenStoryViewer: (String) -> Unit,
    onOpenLiveViewer: (LiveStream) -> Unit,
    onOpenBluetoothShare: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenLightbox: (String) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()

    val postsState by vm.postsState.collectAsState()
    val likedPostIds by vm.likedPostIds.collectAsState()
    val followingIds by vm.followingIds.collectAsState()
    val privateAcct by vm.privateAccount.collectAsState()
    val stories by vm.stories.collectAsState()
    val viewedStoryIds by vm.viewedStoryIds.collectAsState()
    val allUsers by vm.allUsers.collectAsState()
    val activeLives by vm.activeLives.collectAsState()

    val blockedUids = privateAcct?.blockedUids?.toSet() ?: emptySet()
    val savedPostIds = privateAcct?.savedPostIds ?: emptyList()

    var selectedFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Following, 2=Trending
    var commentsPost by remember { mutableStateOf<Post?>(null) }
    var sharePost by remember { mutableStateOf<Post?>(null) }
    var snackbarMessage by remember { mutableStateOf<String?>(null) }

    val nowMs = System.currentTimeMillis()
    val activeStories = remember(stories, blockedUids, nowMs) {
        stories.filter { it.expiresAtMs > nowMs && it.authorId !in blockedUids }
    }
    val storiesByAuthor = remember(activeStories) {
        activeStories.groupBy { it.authorId }.values.map { it.first() }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Stories Row
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(74.dp)
                                    .clickable {
                                        SoundEffects.playClick()
                                        onOpenStoryStudio()
                                    }
                                    .testTag("story_create_bubble")
                            ) {
                                Box(contentAlignment = Alignment.BottomEnd) {
                                    AgoAvatar(
                                        photoBase64 = myProfile.photoBase64,
                                        contentDescription = strings.yourStory,
                                        size = 66.dp,
                                        ringColor = AgoLatte,
                                        ringWidth = 2.5.dp,
                                        onClick = onOpenStoryStudio,
                                        onLongPressOpenLightbox = onOpenLightbox
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(AgoYellow)
                                            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = AgoEspresso, modifier = Modifier.size(14.dp))
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.yourStory,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }

                        items(storiesByAuthor, key = { it.authorId }) { story ->
                            val authorStories = activeStories.filter { it.authorId == story.authorId }
                            val allViewed = authorStories.all { it.id in viewedStoryIds }
                            val ringColor = if (allViewed) AgoMutedGrey else AgoCaramel
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(74.dp)
                                    .clickable {
                                        SoundEffects.playClick()
                                        onOpenStoryViewer(story.authorId)
                                    }
                                    .testTag("story_bubble_${story.authorId}")
                            ) {
                                AgoAvatar(
                                    photoBase64 = story.authorPhotoBase64,
                                    contentDescription = story.authorUsername,
                                    size = 66.dp,
                                    ringColor = ringColor,
                                    ringWidth = 3.dp,
                                    onClick = { onOpenStoryViewer(story.authorId) },
                                    onLongPressOpenLightbox = onOpenLightbox
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = story.authorUsername,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }
            }

            // Live Streams Banner if active
            if (activeLives.isNotEmpty()) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(activeLives, key = { it.id }) { live ->
                            Surface(
                                color = AgoLatte,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .clickable {
                                        SoundEffects.playClick()
                                        onOpenLiveViewer(live)
                                    }
                                    .testTag("live_banner_${live.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(AgoYellow)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("LIVE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = AgoEspresso)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${live.hostName}: ${live.title}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AgoEspresso,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("${live.viewerCount}", style = MaterialTheme.typography.labelSmall, color = AgoCaramel)
                                }
                            }
                        }
                    }
                }
            }

            // Feed Filter Chips
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(strings.allPosts, strings.followingTab, strings.trendingTab).forEachIndexed { idx, label ->
                        val active = selectedFilter == idx
                        Surface(
                            color = if (active) AgoCaramel else AgoLatte,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .clickable {
                                    SoundEffects.playClick()
                                    selectedFilter = idx
                                }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) AgoWhite else AgoEspresso,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Posts Feed
            when (val state = postsState) {
                is UiState.Loading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AgoCaramel)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            color = AgoLatte,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        ) {
                            Text(
                                text = state.message,
                                color = AgoEspresso,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    val filtered = state.data
                        .filter { it.authorId !in blockedUids }
                        .let { list ->
                            when (selectedFilter) {
                                1 -> list.filter { it.authorId in followingIds || it.authorId == myProfile.userId }
                                2 -> list.sortedByDescending { it.likesCount * 2 + it.commentsCount }
                                else -> list
                            }
                        }

                    if (filtered.isEmpty()) {
                        item {
                            Surface(
                                color = AgoLatte.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = AgoCaramel, modifier = Modifier.size(48.dp))
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = strings.noPostsYet,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                        }
                    } else {
                        items(filtered, key = { it.id }) { post ->
                            val liked = post.id in likedPostIds
                            val saved = post.id in savedPostIds
                            val isFollowingAuthor = post.authorId in followingIds
                            FeedPostCard(
                                post = post,
                                isSelf = post.authorId == myProfile.userId,
                                isFollowingAuthor = isFollowingAuthor,
                                isLiked = liked,
                                isSaved = saved,
                                onLoadVideoChunks = { vm.repo.loadPostChunksBase64(post.id) },
                                onTapAuthor = { onOpenUserProfile(post.authorId) },
                                onToggleFollow = {
                                    SoundEffects.playFollow()
                                    scope.launch { vm.repo.toggleFollow(post.authorId, isFollowingAuthor) }
                                },
                                onToggleLike = { forceLike ->
                                    if (!forceLike || !liked) {
                                        SoundEffects.playLikePop(context)
                                        scope.launch { vm.repo.togglePostLike(post.id, liked) }
                                    } else {
                                        SoundEffects.playLikePop(context)
                                    }
                                },
                                onOpenComments = {
                                    SoundEffects.playComment()
                                    commentsPost = post
                                },
                                onOpenShare = {
                                    SoundEffects.playShare()
                                    sharePost = post
                                },
                                onDownload = {
                                    SoundEffects.playClick()
                                    scope.launch {
                                        val ok = downloadPostToGallery(context, vm, post)
                                        snackbarMessage = if (ok) strings.savedToGallery else "Download failed"
                                    }
                                },
                                onToggleSave = {
                                    SoundEffects.playClick()
                                    scope.launch { vm.repo.toggleSavePost(post.id, savedPostIds) }
                                },
                                onLongPressAvatar = onOpenLightbox
                            )
                        }
                    }
                }
            }
        }

        if (snackbarMessage != null) {
            LaunchedEffect(snackbarMessage) {
                kotlinx.coroutines.delay(2200)
                snackbarMessage = null
            }
            Surface(
                color = AgoCaramel,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = snackbarMessage ?: "",
                    color = AgoWhite,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }

    commentsPost?.let { post ->
        CommentsSheet(
            vm = vm,
            post = post,
            myProfile = myProfile,
            onTapAuthor = {
                commentsPost = null
                onOpenUserProfile(it)
            },
            onLongPressAvatar = onOpenLightbox,
            onDismiss = { commentsPost = null }
        )
    }

    sharePost?.let { post ->
        SharePostSheet(
            post = post,
            allUsers = allUsers.filter { it.userId != myProfile.userId && it.userId !in blockedUids },
            onSendToAgoFriend = { friend ->
                scope.launch {
                    val chatRes = vm.socialRepo.openOrCreateDirectChat(friend.userId)
                    chatRes.onSuccess { chatId ->
                        val preview = if (post.mediaType == "PHOTO") post.mediaBase64 else ""
                        val thread = ChatThread(
                            id = chatId,
                            chatType = "DIRECT",
                            memberUids = listOf(myProfile.userId, friend.userId).sorted()
                        )
                        vm.socialRepo.sendMessage(
                            chat = thread,
                            sender = myProfile,
                            messageType = "POST_SHARE",
                            text = post.caption.ifBlank { "Shared post from @${post.authorUsername}" },
                            sharedPostId = post.id,
                            sharedPostPreviewBase64 = preview,
                            sharedPostAuthor = "@${post.authorUsername}"
                        )
                        sharePost = null
                        onOpenChat(chatId)
                    }
                }
            },
            onBluetooth = {
                sharePost = null
                onOpenBluetoothShare()
            },
            onWhatsApp = {
                val shareText = "Check out @${post.authorUsername} on AGO: ${post.caption}"
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                    setPackage("com.whatsapp")
                }
                runCatching { context.startActivity(intent) }.onFailure {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }, strings.share))
                }
                sharePost = null
            },
            onCopyLink = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("AGO Post", "https://ago.app/post/${post.id}"))
                snackbarMessage = strings.linkCopied
                sharePost = null
            },
            onDismiss = { sharePost = null }
        )
    }
}

@Composable
fun FeedPostCard(
    post: Post,
    isSelf: Boolean,
    isFollowingAuthor: Boolean,
    isLiked: Boolean,
    isSaved: Boolean,
    onLoadVideoChunks: suspend () -> Result<String>,
    onTapAuthor: () -> Unit,
    onToggleFollow: () -> Unit,
    onToggleLike: (Boolean) -> Unit,
    onOpenComments: () -> Unit,
    onOpenShare: () -> Unit,
    onDownload: () -> Unit,
    onToggleSave: () -> Unit,
    onLongPressAvatar: (String) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val view = LocalView.current

    var heartBurstTrigger by remember { mutableIntStateOf(0) }
    val heartScale = remember { Animatable(1f) }

    LaunchedEffect(isLiked) {
        if (isLiked) {
            heartScale.animateTo(1.3f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
            heartScale.animateTo(1f, spring())
        }
    }

    var videoFile by remember(post.id) { mutableStateOf<File?>(null) }
    LaunchedEffect(post.id, post.mediaType, post.mediaBase64, post.hasChunks) {
        if (post.mediaType == "VIDEO") {
            val cached = File(context.cacheDir, "post_${post.id}.mp4")
            if (cached.exists() && cached.length() > 0) {
                videoFile = cached
            } else {
                val b64 = if (post.hasChunks) {
                    onLoadVideoChunks().getOrDefault("")
                } else {
                    post.mediaBase64
                }
                if (b64.isNotBlank()) {
                    videoFile = MediaUtils.writeBase64ToCacheFile(context, b64, "post_${post.id}.mp4")
                }
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .testTag("post_card_${post.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Post Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).clickable { onTapAuthor() }
                ) {
                    AgoAvatar(
                        photoBase64 = post.authorPhotoBase64,
                        contentDescription = post.authorUsername,
                        size = 42.dp,
                        ringColor = AgoLatte,
                        onClick = onTapAuthor,
                        onLongPressOpenLightbox = onLongPressAvatar
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = post.authorName.ifBlank { post.authorUsername },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val dateStr = remember(post.createdAt) {
                            post.createdAt?.toDate()?.let {
                                SimpleDateFormat("MMM d • HH:mm", Locale.getDefault()).format(it)
                            } ?: "Just now"
                        }
                        Text(
                            text = "@${post.authorUsername} • $dateStr",
                            style = MaterialTheme.typography.labelSmall,
                            color = AgoCaramel
                        )
                    }
                }

                if (!isSelf) {
                    Surface(
                        color = if (isFollowingAuthor) AgoLatte else AgoYellow,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.clickable { onToggleFollow() }
                    ) {
                        Text(
                            text = if (isFollowingAuthor) strings.unfollow else strings.follow,
                            style = MaterialTheme.typography.labelLarge,
                            color = AgoEspresso,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Media Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 380.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AgoLatte),
                contentAlignment = Alignment.Center
            ) {
                if (post.mediaType == "VIDEO") {
                    AgoVideoPlayer(
                        videoFile = videoFile,
                        onDoubleTapLike = {
                            heartBurstTrigger++
                            onToggleLike(true)
                        },
                        modifier = Modifier.fillMaxWidth().height(320.dp)
                    )
                } else {
                    val bitmap = remember(post.mediaBase64) { MediaUtils.decodeBase64Bitmap(post.mediaBase64) }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = post.caption,
                            contentScale = ContentScale.Crop,
                            colorFilter = AgoFilters.colorFilterFor(post.filterName),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp)
                                .pointerInput(post.id) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            heartBurstTrigger++
                                            onToggleLike(true)
                                        }
                                    )
                                }
                        )
                    } else {
                        Icon(Icons.Outlined.Image, contentDescription = null, tint = AgoCaramel, modifier = Modifier.size(48.dp))
                    }
                }

                if (post.filterName != "Original" && post.filterName.isNotBlank()) {
                    Surface(
                        color = AgoEspresso.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                    ) {
                        Text(
                            text = post.filterName,
                            style = MaterialTheme.typography.labelSmall,
                            color = AgoWhite,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                DoubleTapHeartOverlay(triggerKey = heartBurstTrigger)
            }

            Spacer(Modifier.height(10.dp))

            // Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Heart + count
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                SoundEffects.playClick(view)
                                onToggleLike(false)
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("like_button_${post.id}")
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Like",
                            tint = if (isLiked) AgoCaramel else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer(scaleX = heartScale.value, scaleY = heartScale.value)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = post.likesCount.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isLiked) AgoCaramel else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(Modifier.width(10.dp))

                    // Comment + count
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenComments() }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("comment_button_${post.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Comment",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = post.commentsCount.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    IconButton(onClick = onOpenShare, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Outlined.Share, contentDescription = strings.share, tint = MaterialTheme.colorScheme.onSurface)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDownload, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Outlined.Download, contentDescription = "Download", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = onToggleSave, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = "Save",
                            tint = if (isSaved) AgoCaramel else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (post.caption.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = post.caption,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(
    vm: AgoViewModel,
    post: Post,
    myProfile: UserProfile,
    onTapAuthor: (String) -> Unit,
    onLongPressAvatar: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val comments by vm.repo.observeComments(post.id).collectAsState(initial = emptyList())
    var commentText by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<Comment?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 340.dp, max = 560.dp)
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = strings.comments,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(comments, key = { it.id }) { comment ->
                    val isReply = comment.parentCommentId.isNotBlank()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = if (isReply) 32.dp else 0.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        AgoAvatar(
                            photoBase64 = comment.authorPhotoBase64,
                            contentDescription = comment.authorUsername,
                            size = 34.dp,
                            onClick = { onTapAuthor(comment.authorId) },
                            onLongPressOpenLightbox = onLongPressAvatar
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "@${comment.authorUsername}",
                                style = MaterialTheme.typography.labelLarge,
                                color = AgoCaramel,
                                modifier = Modifier.clickable { onTapAuthor(comment.authorId) }
                            )
                            Text(
                                text = comment.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text(
                                    text = "${comment.likesCount} ❤",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AgoCaramel,
                                    modifier = Modifier.clickable {
                                        SoundEffects.playLikePop()
                                        scope.launch { vm.repo.toggleCommentLike(post.id, comment.id) }
                                    }
                                )
                                Text(
                                    text = strings.reply,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AgoCaramel,
                                    modifier = Modifier.clickable {
                                        replyingTo = comment
                                        commentText = "@${comment.authorUsername} "
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (replyingTo != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${strings.reply} @${replyingTo?.authorUsername}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AgoCaramel
                    )
                    IconButton(onClick = { replyingTo = null }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = commentText,
                    onValueChange = { commentText = it },
                    placeholder = { Text(strings.writeComment) },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (commentText.isNotBlank()) {
                            SoundEffects.playSend()
                            val parentId = replyingTo?.id ?: ""
                            val textToSend = commentText
                            commentText = ""
                            replyingTo = null
                            scope.launch {
                                vm.repo.addComment(post.id, myProfile, textToSend, parentId)
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(AgoYellow)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.send, tint = AgoEspresso)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharePostSheet(
    post: Post,
    allUsers: List<UserProfile>,
    onSendToAgoFriend: (UserProfile) -> Unit,
    onBluetooth: () -> Unit,
    onWhatsApp: () -> Unit,
    onCopyLink: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAgoStrings.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp)) {
            Text(strings.share, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                ShareChannelTile(Icons.Filled.Bluetooth, "Bluetooth", onBluetooth)
                ShareChannelTile(Icons.Filled.Chat, strings.shareWhatsApp, onWhatsApp)
                ShareChannelTile(Icons.Filled.Link, strings.copyLink, onCopyLink)
            }

            Spacer(Modifier.height(18.dp))
            Text(strings.shareToAgoFriend, style = MaterialTheme.typography.titleMedium, color = AgoCaramel)
            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(allUsers, key = { it.userId }) { friend ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(72.dp).clickable { onSendToAgoFriend(friend) }
                    ) {
                        AgoAvatar(
                            photoBase64 = friend.photoBase64,
                            contentDescription = friend.fullName,
                            size = 54.dp,
                            ringColor = AgoCaramel,
                            onClick = { onSendToAgoFriend(friend) },
                            onLongPressOpenLightbox = {}
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = friend.fullName,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ShareChannelTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onClick() }) {
        Box(
            modifier = Modifier.size(52.dp).clip(CircleShape).background(AgoLatte),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = AgoEspresso)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

private suspend fun downloadPostToGallery(context: Context, vm: AgoViewModel, post: Post): Boolean {
    return if (post.mediaType == "VIDEO") {
        val b64 = if (post.hasChunks) vm.repo.loadPostChunksBase64(post.id).getOrDefault("") else post.mediaBase64
        if (b64.isBlank()) return false
        val file = MediaUtils.writeBase64ToCacheFile(context, b64, "dl_${post.id}.mp4") ?: return false
        MediaUtils.saveVideoFileToGallery(context, file, "AGO_${post.id}")
    } else {
        val bmp = MediaUtils.decodeBase64Bitmap(post.mediaBase64) ?: return false
        val filtered = AgoFilters.applyFilterToBitmap(bmp, post.filterName)
        MediaUtils.saveBitmapToGallery(context, filtered, "AGO_${post.id}")
    }
}
