package com.example.ui.screens

import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.LiveStream
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoAvatar
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import com.example.webrtc.WebRtcManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer

@Composable
fun LiveStreamScreen(
    vm: AgoViewModel,
    myProfile: UserProfile,
    initialLiveId: String?,
    initialTitle: String,
    onBack: () -> Unit,
    onOpenLightbox: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val allUsers by vm.allUsers.collectAsState()
    val activeLives by vm.activeLives.collectAsState()

    var liveId by remember { mutableStateOf(initialLiveId) }
    val currentLive = activeLives.firstOrNull { it.id == liveId }
    val isHost = initialLiveId == null || currentLive?.hostId == myProfile.userId

    var isMuted by remember { mutableStateOf(false) }
    var commentText by remember { mutableStateOf("") }
    var floatingHeartCount by remember { mutableIntStateOf(0) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var showEndLiveDialog by remember { mutableStateOf(false) }
    var lastFrameB64 by remember { mutableStateOf("") }

    val webRtc = remember { WebRtcManager(context) }

    LaunchedEffect(Unit) {
        if (initialLiveId == null) {
            webRtc.initialize(
                isVideo = true,
                localView = null,
                remoteView = null,
                onIceCandidate = {}
            )
            webRtc.createOffer { sdp ->
                scope.launch {
                    vm.socialRepo.startLiveStream(myProfile, initialTitle, sdp).onSuccess { newId ->
                        liveId = newId
                    }
                }
            }
        } else {
            vm.socialRepo.joinLiveViewer(initialLiveId)
        }
    }

    DisposableEffect(Unit) {
        onDispose { webRtc.release() }
    }

    val comments by remember(liveId) {
        if (liveId != null) vm.socialRepo.observeLiveComments(liveId!!) else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())

    val coHostIds = currentLive?.coHostIds ?: emptyList()
    val isCoHostSplit = coHostIds.isNotEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AgoEspresso)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Video Stage (Split screen if co-host joined)
        if (isCoHostSplit) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LiveVideoStage(webRtc = webRtc, isHost = isHost, live = currentLive)
                }
                HorizontalDivider(color = AgoYellow, thickness = 2.dp)
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().background(AgoDarkCard),
                    contentAlignment = Alignment.Center
                ) {
                    val coHost = allUsers.firstOrNull { it.userId == coHostIds.first() }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AgoAvatar(
                            photoBase64 = coHost?.photoBase64 ?: "",
                            contentDescription = "Co-Host",
                            size = 84.dp,
                            ringColor = AgoYellow,
                            onLongPressOpenLightbox = onOpenLightbox
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("Co-Host: ${coHost?.fullName ?: "Friend"}", color = AgoWhite, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LiveVideoStage(webRtc = webRtc, isHost = isHost, live = currentLive)
        }

        // Top Live Bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = AgoYellow, shape = RoundedCornerShape(12.dp)) {
                    Text("LIVE", color = AgoEspresso, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
                Spacer(Modifier.width(8.dp))
                Surface(color = AgoEspresso.copy(alpha = 0.7f), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Visibility, contentDescription = null, tint = AgoWhite, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("${currentLive?.viewerCount ?: 1}", color = AgoWhite)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (isHost) {
                    IconButton(
                        onClick = { showInviteDialog = true },
                        modifier = Modifier.size(44.dp).clip(CircleShape).background(AgoEspresso.copy(alpha = 0.7f))
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Invite Friends", tint = AgoYellow)
                    }
                    IconButton(
                        onClick = { webRtc.switchCamera() },
                        modifier = Modifier.size(44.dp).clip(CircleShape).background(AgoEspresso.copy(alpha = 0.7f))
                    ) {
                        Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera", tint = AgoWhite)
                    }
                    Button(
                        onClick = { showEndLiveDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("end_live_button")
                    ) {
                        Text(strings.endLive, fontWeight = FontWeight.Bold)
                    }
                } else {
                    if (myProfile.userId in (currentLive?.invitedFriendIds ?: emptyList()) && myProfile.userId !in coHostIds) {
                        Button(
                            onClick = {
                                liveId?.let { id -> scope.launch { vm.socialRepo.joinAsCoHost(id, coHostIds) } }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                        ) { Text("Join Co-Host") }
                    }
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.Close, contentDescription = "Leave Live", tint = AgoWhite)
                    }
                }
            }
        }

        // Title Pill
        Surface(
            color = AgoEspresso.copy(alpha = 0.65f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.align(Alignment.TopStart).padding(top = 66.dp, start = 14.dp)
        ) {
            Text(
                text = currentLive?.title ?: initialTitle,
                color = AgoWhite,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // Floating #C9A87C Hearts
        val totalHearts = (currentLive?.heartsCount ?: 0L).toInt() + floatingHeartCount
        if (floatingHeartCount > 0) {
            FloatingLiveHeart(trigger = floatingHeartCount, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 26.dp, bottom = 96.dp))
        }

        // Live Comments & Bottom Input
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(0.82f).heightIn(max = 180.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(comments, key = { it.id }) { comment ->
                    Surface(color = AgoEspresso.copy(alpha = 0.62f), shape = RoundedCornerShape(14.dp)) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${comment.authorName}: ", color = AgoYellow, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                            Text(comment.text, color = AgoWhite, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = commentText,
                    onValueChange = { commentText = it },
                    placeholder = { Text("Comment live...", color = AgoLatte) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AgoWhite,
                        unfocusedTextColor = AgoWhite,
                        focusedBorderColor = AgoCaramel,
                        unfocusedBorderColor = AgoWhite.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (commentText.isNotBlank() && liveId != null) {
                            SoundEffects.playSend()
                            val msg = commentText
                            commentText = ""
                            scope.launch { vm.socialRepo.sendLiveComment(liveId!!, myProfile, msg) }
                        }
                    },
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(AgoYellow)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.send, tint = AgoEspresso)
                }
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        SoundEffects.playLikePop(context)
                        floatingHeartCount++
                        liveId?.let { id -> scope.launch { vm.socialRepo.sendLiveHeart(id) } }
                    },
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(AgoEspresso.copy(alpha = 0.7f))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Favorite, contentDescription = "Heart", tint = AgoCaramel, modifier = Modifier.size(20.dp))
                        Text("$totalHearts", color = AgoWhite, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (isHost) {
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            isMuted = !isMuted
                            webRtc.setMicMuted(isMuted)
                        },
                        modifier = Modifier.size(44.dp).clip(CircleShape).background(AgoEspresso.copy(alpha = 0.7f))
                    ) {
                        Icon(if (isMuted) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Mute", tint = AgoWhite)
                    }
                }
            }
        }
    }

    if (showInviteDialog && liveId != null) {
        val friends = allUsers.filter { it.userId != myProfile.userId }
        AlertDialog(
            onDismissRequest = { showInviteDialog = false },
            title = { Text("Invite Friends to Live") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(friends, key = { it.userId }) { friend ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        vm.socialRepo.inviteToLive(liveId!!, friend.userId, currentLive?.invitedFriendIds ?: emptyList())
                                    }
                                    showInviteDialog = false
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AgoAvatar(photoBase64 = friend.photoBase64, contentDescription = friend.fullName, size = 40.dp, onLongPressOpenLightbox = {})
                            Spacer(Modifier.width(10.dp))
                            Text(friend.fullName, modifier = Modifier.weight(1f))
                            Text("Invite", color = AgoCaramel, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showInviteDialog = false }) { Text("Done") } }
        )
    }

    if (showEndLiveDialog) {
        AlertDialog(
            onDismissRequest = { showEndLiveDialog = false },
            title = { Text(strings.endLive) },
            text = { Text("Save this live broadcast before closing?") },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                val fallbackB64 = lastFrameB64.ifBlank { myProfile.photoBase64 }
                                vm.repo.createPost(
                                    author = myProfile,
                                    mediaType = "PHOTO",
                                    mediaBase64 = fallbackB64,
                                    chunks = emptyList(),
                                    filterName = "Original",
                                    caption = "LIVE Replay: ${currentLive?.title ?: initialTitle}",
                                    durationSeconds = 0L
                                )
                                liveId?.let { vm.socialRepo.endLiveStream(it) }
                                showEndLiveDialog = false
                                onBack()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save as Post") }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val fallbackB64 = lastFrameB64.ifBlank { myProfile.photoBase64 }
                                vm.repo.createStory(
                                    author = myProfile,
                                    mediaType = "PHOTO",
                                    mediaBase64 = fallbackB64,
                                    chunks = emptyList(),
                                    filterName = "Original",
                                    musicTitle = "",
                                    musicVolume = 1.0,
                                    playbackSpeed = 1.0,
                                    overlayJson = "[]",
                                    pollQuestion = "",
                                    pollOptionA = "",
                                    pollOptionB = "",
                                    questionPrompt = "",
                                    highlightTitle = ""
                                )
                                liveId?.let { vm.socialRepo.endLiveStream(it) }
                                showEndLiveDialog = false
                                onBack()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save as Story") }

                    TextButton(
                        onClick = {
                            scope.launch {
                                liveId?.let { vm.socialRepo.endLiveStream(it) }
                                showEndLiveDialog = false
                                onBack()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Delete & End") }
                }
            }
        )
    }
}

@Composable
private fun LiveVideoStage(
    webRtc: WebRtcManager,
    isHost: Boolean,
    live: LiveStream?
) {
    if (isHost) {
        AndroidView(
            factory = { ctx ->
                SurfaceViewRenderer(ctx).apply {
                    init(webRtc.eglContext, null)
                    setMirror(true)
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    webRtc.initialize(
                        isVideo = true,
                        localView = this,
                        remoteView = null,
                        onIceCandidate = {}
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    } else {
        val frameBmp = remember(live?.previewFrameBase64) {
            MediaUtils.decodeBase64Bitmap(live?.previewFrameBase64 ?: "")
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (frameBmp != null) {
                Image(bitmap = frameBmp.asImageBitmap(), contentDescription = "Live Video", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AgoAvatar(
                        photoBase64 = live?.hostPhotoBase64 ?: "",
                        contentDescription = live?.hostName ?: "",
                        size = 110.dp,
                        ringColor = AgoYellow,
                        onLongPressOpenLightbox = {}
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("${live?.hostName ?: "Host"} is live", color = AgoWhite, style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}

@Composable
private fun FloatingLiveHeart(trigger: Int, modifier: Modifier = Modifier) {
    val yOffset = remember(trigger) { Animatable(0f) }
    val alpha = remember(trigger) { Animatable(1f) }
    LaunchedEffect(trigger) {
        launch { yOffset.animateTo(-220f, tween(1100)) }
        launch { alpha.animateTo(0f, tween(1100)) }
    }
    Icon(
        imageVector = Icons.Filled.Favorite,
        contentDescription = null,
        tint = AgoCaramel.copy(alpha = alpha.value),
        modifier = modifier.offset(y = yOffset.value.dp).size(36.dp)
    )
}
