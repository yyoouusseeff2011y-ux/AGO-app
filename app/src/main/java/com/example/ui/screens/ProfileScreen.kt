package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.firestore.UiState
import com.example.data.model.Post
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoAvatar
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    vm: AgoViewModel,
    targetUserId: String,
    myProfile: UserProfile,
    onOpenChatWithUser: (String) -> Unit,
    onStartCallWithUser: (UserProfile, Boolean) -> Unit,
    onOpenStoryViewer: (String) -> Unit,
    onOpenQrCode: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: (() -> Unit)? = null,
    onOpenLightbox: (String) -> Unit
) {
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val allUsers by vm.allUsers.collectAsState()
    val postsState by vm.postsState.collectAsState()
    val stories by vm.stories.collectAsState()
    val followingIds by vm.followingIds.collectAsState()
    val privateAcct by vm.privateAccount.collectAsState()

    val isSelf = targetUserId == myProfile.userId
    val profile = if (isSelf) myProfile else allUsers.firstOrNull { it.userId == targetUserId }
    val allPosts = (postsState as? UiState.Success)?.data ?: emptyList()

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Posts, 1=Saved
    var showEditDialog by remember { mutableStateOf(false) }

    if (profile == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AgoCaramel)
        }
        return
    }

    val isFollowing = profile.userId in followingIds
    val blockedUids = privateAcct?.blockedUids ?: emptyList()
    val isBlocked = profile.userId in blockedUids
    val savedIds = privateAcct?.savedPostIds?.toSet() ?: emptySet()

    val userPosts = remember(allPosts, profile.userId) {
        allPosts.filter { it.authorId == profile.userId }
    }
    val savedPosts = remember(allPosts, savedIds) {
        allPosts.filter { it.id in savedIds }
    }
    val highlights = remember(stories, profile.userId) {
        stories.filter { it.authorId == profile.userId && it.highlightTitle.isNotBlank() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (onBack != null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
                    }
                    Text("@${profile.username}", style = MaterialTheme.typography.titleLarge)
                }
            }
        }

        // Top Profile Card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AgoAvatar(
                        photoBase64 = profile.photoBase64,
                        contentDescription = profile.fullName,
                        size = 98.dp,
                        ringColor = AgoCaramel,
                        ringWidth = 3.dp,
                        onClick = { onOpenLightbox(profile.photoBase64) },
                        onLongPressOpenLightbox = onOpenLightbox
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = profile.fullName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "@${profile.username}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AgoCaramel
                    )
                    if (profile.bio.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = profile.bio,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ProfileStat(userPosts.size.toLong(), strings.posts)
                        ProfileStat(profile.followersCount, strings.followers)
                        ProfileStat(profile.followingCount, strings.following)
                    }

                    Spacer(Modifier.height(16.dp))

                    if (isSelf) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    SoundEffects.playClick()
                                    showEditDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.weight(1f).testTag("edit_profile_button")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.editProfile)
                            }
                            OutlinedButton(
                                onClick = {
                                    SoundEffects.playClick()
                                    onOpenQrCode()
                                },
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.testTag("profile_qr_button")
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = strings.myQr, tint = AgoCaramel)
                            }
                            OutlinedButton(
                                onClick = {
                                    SoundEffects.playClick()
                                    onOpenSettings()
                                },
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.testTag("profile_settings_button")
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = strings.settings, tint = AgoCaramel)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    SoundEffects.playFollow()
                                    scope.launch { vm.repo.toggleFollow(profile.userId, isFollowing) }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isFollowing) AgoLatte else AgoYellow,
                                    contentColor = AgoEspresso
                                ),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isFollowing) strings.unfollow else strings.follow)
                            }
                            OutlinedButton(
                                onClick = {
                                    SoundEffects.playOpenChat()
                                    scope.launch {
                                        vm.socialRepo.openOrCreateDirectChat(profile.userId).onSuccess { chatId ->
                                            onOpenChatWithUser(chatId)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Icon(Icons.Default.Chat, contentDescription = "Message", tint = AgoCaramel)
                            }
                            OutlinedButton(
                                onClick = { onStartCallWithUser(profile, true) },
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = "Video Call", tint = AgoCaramel)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch { vm.repo.toggleBlockUser(profile.userId, blockedUids) }
                                },
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Icon(
                                    if (isBlocked) Icons.Default.CheckCircle else Icons.Default.Block,
                                    contentDescription = strings.blockUser,
                                    tint = AgoCaramel
                                )
                            }
                        }
                    }
                }
            }
        }

        // Story Highlights
        if (highlights.isNotEmpty()) {
            item {
                Text(strings.highlights, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(highlights, key = { it.id }) { story ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(72.dp).clickable { onOpenStoryViewer(story.authorId) }
                        ) {
                            AgoAvatar(
                                photoBase64 = story.mediaBase64,
                                contentDescription = story.highlightTitle,
                                size = 60.dp,
                                ringColor = AgoCaramel,
                                onClick = { onOpenStoryViewer(story.authorId) },
                                onLongPressOpenLightbox = onOpenLightbox
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = story.highlightTitle,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Grid Tabs (My Posts / Saved Posts)
        if (isSelf) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TabChip(
                        icon = Icons.Outlined.GridOn,
                        label = strings.posts,
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 }
                    )
                    TabChip(
                        icon = Icons.Outlined.BookmarkBorder,
                        label = strings.savedPosts,
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 }
                    )
                }
            }
        }

        val gridPosts = if (selectedTab == 1 && isSelf) savedPosts else userPosts
        if (!isSelf && profile.privateAccount && !isFollowing) {
            item {
                Surface(color = AgoLatte, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = strings.privateAccount,
                        style = MaterialTheme.typography.bodyLarge,
                        color = AgoEspresso,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
        } else {
            items(gridPosts.chunked(3), key = { row -> row.joinToString("_") { it.id } }) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.forEach { post ->
                        PostGridTile(
                            post = post,
                            modifier = Modifier.weight(1f).aspectRatio(1f),
                            onClick = { onOpenLightbox(post.mediaBase64) }
                        )
                    }
                    repeat(3 - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        EditProfileDialog(
            vm = vm,
            profile = profile,
            onDismiss = { showEditDialog = false }
        )
    }
}

@Composable
private fun ProfileStat(count: Long, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(count.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelSmall, color = AgoCaramel)
    }
}

@Composable
private fun TabChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) AgoCaramel else AgoLatte,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) AgoWhite else AgoEspresso, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = if (selected) AgoWhite else AgoEspresso, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PostGridTile(post: Post, modifier: Modifier, onClick: () -> Unit) {
    val bmp = remember(post.mediaBase64) { MediaUtils.decodeBase64Bitmap(post.mediaBase64) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AgoLatte)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = post.caption,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (post.mediaType == "VIDEO") {
            Icon(
                Icons.Default.PlayCircleFilled,
                contentDescription = "Video",
                tint = AgoWhite,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)
            )
        }
    }
}

@Composable
private fun EditProfileDialog(
    vm: AgoViewModel,
    profile: UserProfile,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()

    var fullName by remember { mutableStateOf(profile.fullName) }
    var username by remember { mutableStateOf(profile.username) }
    var bio by remember { mutableStateOf(profile.bio) }
    var photoBase64 by remember { mutableStateOf(profile.photoBase64) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let {
            scope.launch {
                MediaUtils.compressUriToBase64(context, it, maxDim = 360)?.let { b64 -> photoBase64 = b64 }
            }
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) photoBase64 = MediaUtils.encodeBitmapToBase64(bmp, maxDim = 360)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(24.dp)) {
            Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(strings.editProfile, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                AgoAvatar(
                    photoBase64 = photoBase64,
                    contentDescription = fullName,
                    size = 78.dp,
                    ringColor = AgoCaramel,
                    onClick = {},
                    onLongPressOpenLightbox = {}
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { cameraLauncher.launch(null) }) { Text(strings.camera, color = AgoCaramel) }
                    TextButton(onClick = { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(strings.gallery, color = AgoCaramel) }
                }
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text(strings.fullName) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.lowercase().replace(" ", "") },
                    label = { Text(strings.username) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(240) },
                    label = { Text(strings.bio) },
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(errorMsg ?: "", color = AgoCaramel, style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)) {
                        Text(strings.cancel)
                    }
                    Button(
                        onClick = {
                            saving = true
                            errorMsg = null
                            scope.launch {
                                val res = vm.repo.saveUserProfile(
                                    fullName = fullName,
                                    rawUsername = username,
                                    bio = bio,
                                    photoBase64 = photoBase64,
                                    oldUsername = profile.username
                                )
                                saving = false
                                res.onSuccess { onDismiss() }
                                    .onFailure { errorMsg = it.localizedMessage }
                            }
                        },
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(if (saving) "..." else "Save")
                    }
                }
            }
        }
    }
}
