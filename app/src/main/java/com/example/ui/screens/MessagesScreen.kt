package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.model.ChatMessage
import com.example.data.model.ChatThread
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoAvatar
import com.example.ui.components.AgoVideoPlayer
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random

@Composable
fun MessagesListScreen(
    vm: AgoViewModel,
    myProfile: UserProfile,
    onOpenChat: (String) -> Unit,
    onOpenQr: () -> Unit,
    onOpenCallHistory: () -> Unit,
    onOpenLightbox: (String) -> Unit
) {
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val chats by vm.chats.collectAsState()
    val allUsers by vm.allUsers.collectAsState()
    val privateAcct by vm.privateAccount.collectAsState()
    val blocked = privateAcct?.blockedUids?.toSet() ?: emptySet()

    var showNewGroupDialog by remember { mutableStateOf(false) }

    val otherUsers = allUsers.filter { it.userId != myProfile.userId && it.userId !in blocked }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header row with QR top-right + New Group + Call History
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.messages, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            Row {
                IconButton(onClick = onOpenCallHistory, modifier = Modifier.testTag("messages_calls_button")) {
                    Icon(Icons.Default.History, contentDescription = strings.callHistory, tint = AgoCaramel)
                }
                IconButton(
                    onClick = {
                        SoundEffects.playClick()
                        showNewGroupDialog = true
                    },
                    modifier = Modifier.testTag("new_group_button")
                ) {
                    Icon(Icons.Default.GroupAdd, contentDescription = strings.newGroup, tint = AgoCaramel)
                }
                IconButton(
                    onClick = {
                        SoundEffects.playClick()
                        onOpenQr()
                    },
                    modifier = Modifier.testTag("messages_qr_button")
                ) {
                    Icon(Icons.Default.QrCode2, contentDescription = strings.qrCode, tint = AgoEspresso)
                }
            }
        }

        // Quick start 1-1 chat strip
        if (otherUsers.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(otherUsers, key = { it.userId }) { friend ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(64.dp).clickable {
                            SoundEffects.playOpenChat()
                            scope.launch {
                                vm.socialRepo.openOrCreateDirectChat(friend.userId).onSuccess { chatId ->
                                    onOpenChat(chatId)
                                }
                            }
                        }
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            AgoAvatar(
                                photoBase64 = friend.photoBase64,
                                contentDescription = friend.fullName,
                                size = 54.dp,
                                ringColor = AgoLatte,
                                onClick = {
                                    scope.launch {
                                        vm.socialRepo.openOrCreateDirectChat(friend.userId).onSuccess(onOpenChat)
                                    }
                                },
                                onLongPressOpenLightbox = onOpenLightbox
                            )
                            if (friend.online) {
                                Box(
                                    modifier = Modifier
                                        .size(13.dp)
                                        .clip(CircleShape)
                                        .background(AgoYellow)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = friend.fullName,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (chats.isEmpty()) {
                item {
                    Surface(color = AgoLatte.copy(alpha = 0.55f), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, tint = AgoCaramel, modifier = Modifier.size(44.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("No chats yet. Tap a friend or scan a QR code to chat!", color = AgoEspresso)
                        }
                    }
                }
            }

            items(chats, key = { it.id }) { chat ->
                val isGroup = chat.chatType == "GROUP"
                val peerUid = chat.memberUids.firstOrNull { it != myProfile.userId }
                val peer = allUsers.firstOrNull { it.userId == peerUid }
                val title = if (isGroup) chat.title.ifBlank { "Group" } else (peer?.fullName ?: "AGO User")
                val avatarB64 = if (isGroup) chat.photoBase64 else (peer?.photoBase64 ?: "")
                val unread = (chat.unreadCounts[myProfile.userId] ?: 0L).toInt()
                val online = !isGroup && (peer?.online == true)

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            SoundEffects.playOpenChat()
                            onOpenChat(chat.id)
                        }
                        .testTag("chat_row_${chat.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            AgoAvatar(
                                photoBase64 = avatarB64,
                                contentDescription = title,
                                size = 54.dp,
                                ringColor = if (unread > 0) AgoCaramel else AgoLatte,
                                onClick = { onOpenChat(chat.id) },
                                onLongPressOpenLightbox = onOpenLightbox
                            )
                            if (online) {
                                Box(modifier = Modifier.size(13.dp).clip(CircleShape).background(AgoYellow))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = chat.lastMessageText.ifBlank { "Tap to chat" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = AgoCaramel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (unread > 0) {
                            Box(
                                modifier = Modifier.size(26.dp).clip(CircleShape).background(AgoCaramel),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(unread.toString(), color = AgoWhite, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewGroupDialog) {
        CreateGroupDialog(
            friends = otherUsers,
            onCreate = { title, photoB64, selectedUids ->
                scope.launch {
                    vm.socialRepo.createGroupChat(title, photoB64, selectedUids).onSuccess { chatId ->
                        showNewGroupDialog = false
                        onOpenChat(chatId)
                    }
                }
            },
            onDismiss = { showNewGroupDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    vm: AgoViewModel,
    chatId: String,
    myProfile: UserProfile,
    onBack: () -> Unit,
    onStartCall: (ChatThread, Boolean) -> Unit,
    onOpenLightbox: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val chats by vm.chats.collectAsState()
    val allUsers by vm.allUsers.collectAsState()
    val chat = chats.firstOrNull { it.id == chatId }
    val messages by vm.socialRepo.observeMessages(chatId, myProfile.userId).collectAsState(initial = emptyList())

    LaunchedEffect(chat?.id, messages.size) {
        if (chat != null) vm.socialRepo.markChatRead(chat)
    }

    var textInput by remember { mutableStateOf("") }
    var uploadProgress by remember { mutableStateOf<Float?>(null) }
    var showStickers by remember { mutableStateOf(false) }
    var showGroupSettings by remember { mutableStateOf(false) }

    // Voice recording
    var isRecordingVoice by remember { mutableStateOf(false) }
    var voiceSeconds by remember { mutableIntStateOf(0) }
    var voiceRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var voiceOutputFile by remember { mutableStateOf<File?>(null) }
    var voiceWaveSamples by remember { mutableStateOf<List<Int>>(emptyList()) }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            voiceSeconds = 0
            voiceWaveSamples = emptyList()
            while (isRecordingVoice && voiceSeconds < 120) {
                delay(250)
                val amp = runCatching { (voiceRecorder?.maxAmplitude ?: 1000) / 1500 }.getOrDefault(4).coerceIn(2, 18)
                voiceWaveSamples = (voiceWaveSamples + amp).takeLast(28)
                if (voiceWaveSamples.size % 4 == 0) voiceSeconds++
            }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null || chat == null) return@rememberLauncherForActivityResult
        val mime = context.contentResolver.getType(uri) ?: ""
        uploadProgress = 0.05f
        scope.launch {
            if (mime.startsWith("video")) {
                val dur = MediaUtils.getVideoDurationSeconds(context, uri) * 1000L
                val (inlineB64, chunks) = MediaUtils.readUriToBase64Chunks(context, uri)
                vm.socialRepo.sendMessage(
                    chat = chat,
                    sender = myProfile,
                    messageType = "VIDEO",
                    mediaBase64 = inlineB64,
                    chunks = chunks,
                    durationMs = dur,
                    onProgress = { uploadProgress = it }
                )
            } else {
                val b64 = MediaUtils.compressUriToBase64(context, uri, maxDim = 760) ?: ""
                vm.socialRepo.sendMessage(
                    chat = chat,
                    sender = myProfile,
                    messageType = "PHOTO",
                    mediaBase64 = b64,
                    onProgress = { uploadProgress = it }
                )
            }
            uploadProgress = null
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null || chat == null) return@rememberLauncherForActivityResult
        uploadProgress = 0.05f
        scope.launch {
            val name = uri.lastPathSegment?.substringAfterLast("/") ?: "document"
            val (inlineB64, chunks) = MediaUtils.readUriToBase64Chunks(context, uri)
            vm.socialRepo.sendMessage(
                chat = chat,
                sender = myProfile,
                messageType = "FILE",
                mediaBase64 = inlineB64,
                chunks = chunks,
                fileName = name,
                onProgress = { uploadProgress = it }
            )
            uploadProgress = null
        }
    }

    if (chat == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AgoCaramel)
        }
        return
    }

    val isGroup = chat.chatType == "GROUP"
    val peer = allUsers.firstOrNull { it.userId == chat.memberUids.firstOrNull { id -> id != myProfile.userId } }
    val title = if (isGroup) chat.title else (peer?.fullName ?: "Chat")
    val avatar = if (isGroup) chat.photoBase64 else (peer?.photoBase64 ?: "")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Chat Bar
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                AgoAvatar(
                    photoBase64 = avatar,
                    contentDescription = title,
                    size = 40.dp,
                    ringColor = AgoCaramel,
                    onLongPressOpenLightbox = onOpenLightbox
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (isGroup) "${chat.memberUids.size} members" else if (peer?.online == true) "Online" else "Offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = AgoCaramel
                    )
                }
                IconButton(onClick = { onStartCall(chat, false) }, modifier = Modifier.testTag("voice_call_button")) {
                    Icon(Icons.Default.Call, contentDescription = "Voice Call", tint = AgoCaramel)
                }
                IconButton(onClick = { onStartCall(chat, true) }, modifier = Modifier.testTag("video_call_button")) {
                    Icon(Icons.Default.Videocam, contentDescription = "Video Call", tint = AgoCaramel)
                }
                if (isGroup) {
                    IconButton(onClick = { showGroupSettings = true }, modifier = Modifier.testTag("group_settings_button")) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Group Settings")
                    }
                }
            }
        }

        if (uploadProgress != null) {
            LinearProgressIndicator(
                progress = { uploadProgress ?: 0f },
                color = AgoCaramel,
                trackColor = AgoLatte,
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
        }

        // Messages Feed
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderId == myProfile.userId
                ChatMessageBubble(
                    vm = vm,
                    msg = msg,
                    isMine = isMine,
                    onOpenLightbox = onOpenLightbox
                )
            }
        }

        // Stickers Strip
        if (showStickers) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().background(AgoLatte.copy(alpha = 0.5f)).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(listOf("☕", "🤎", "✨", "🔥", "👋", "🎉", "🌟", "🥐", "💛", "🎶")) { st ->
                    Text(
                        text = st,
                        fontSize = 30.sp,
                        modifier = Modifier.clickable {
                            SoundEffects.playSend()
                            scope.launch {
                                vm.socialRepo.sendMessage(chat, myProfile, "STICKER", text = st)
                            }
                            showStickers = false
                        }
                    )
                }
            }
        }

        // Input Composer
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showStickers = !showStickers }) {
                    Icon(Icons.Default.EmojiEmotions, contentDescription = "Stickers", tint = AgoCaramel)
                }
                IconButton(onClick = {
                    mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }) {
                    Icon(Icons.Default.Image, contentDescription = "Photo/Video", tint = AgoCaramel)
                }
                IconButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Default.AttachFile, contentDescription = "File", tint = AgoCaramel)
                }

                if (isRecordingVoice) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(AgoLatte)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("REC ${voiceSeconds}s", color = AgoEspresso, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        voiceWaveSamples.forEach { h ->
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 1.dp)
                                    .width(3.dp)
                                    .height(h.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(AgoCaramel)
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        placeholder = { Text(strings.typeMessage) },
                        shape = RoundedCornerShape(20.dp),
                        maxLines = 3,
                        modifier = Modifier.weight(1f).testTag("chat_message_input")
                    )
                }

                Spacer(Modifier.width(6.dp))

                if (textInput.isBlank()) {
                    IconButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@IconButton
                            }
                            if (!isRecordingVoice) {
                                val f = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
                                voiceOutputFile = f
                                runCatching {
                                    val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                                    rec.setAudioSource(MediaRecorder.AudioSource.MIC)
                                    rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                    rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                    rec.setOutputFile(f.absolutePath)
                                    rec.prepare()
                                    rec.start()
                                    voiceRecorder = rec
                                    isRecordingVoice = true
                                }
                            } else {
                                isRecordingVoice = false
                                runCatching {
                                    voiceRecorder?.stop()
                                    voiceRecorder?.release()
                                }
                                voiceRecorder = null
                                val file = voiceOutputFile
                                if (file != null && file.exists()) {
                                    scope.launch {
                                        val (b64, chunks) = MediaUtils.bytesToBase64Chunks(file.readBytes())
                                        val waveStr = voiceWaveSamples.ifEmpty { List(16) { Random.nextInt(4, 16) } }.joinToString(",")
                                        vm.socialRepo.sendMessage(
                                            chat = chat,
                                            sender = myProfile,
                                            messageType = "VOICE",
                                            mediaBase64 = b64,
                                            chunks = chunks,
                                            durationMs = (voiceSeconds * 1000L).coerceAtLeast(1000L),
                                            waveform = waveStr
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (isRecordingVoice) AgoYellow else AgoLatte)
                            .testTag("voice_record_button")
                    ) {
                        Icon(if (isRecordingVoice) Icons.Default.Stop else Icons.Default.Mic, contentDescription = "Voice", tint = AgoEspresso)
                    }
                } else {
                    IconButton(
                        onClick = {
                            SoundEffects.playSend()
                            val msg = textInput
                            textInput = ""
                            scope.launch { vm.socialRepo.sendMessage(chat, myProfile, "TEXT", text = msg) }
                        },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(AgoYellow).testTag("chat_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.send, tint = AgoEspresso)
                    }
                }
            }
        }
    }

    if (showGroupSettings) {
        GroupSettingsSheet(
            vm = vm,
            chat = chat,
            myUid = myProfile.userId,
            allUsers = allUsers,
            onDeletedOrLeft = {
                showGroupSettings = false
                onBack()
            },
            onDismiss = { showGroupSettings = false }
        )
    }
}

@Composable
private fun ChatMessageBubble(
    vm: AgoViewModel,
    msg: ChatMessage,
    isMine: Boolean,
    onOpenLightbox: (String) -> Unit
) {
    val context = LocalContext.current
    var playingVoice by remember { mutableStateOf(false) }
    var voicePlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var videoFile by remember(msg.id) { mutableStateOf<File?>(null) }

    LaunchedEffect(msg.id, msg.messageType) {
        if (msg.messageType == "VIDEO") {
            val b64 = if (msg.hasChunks) vm.socialRepo.loadChatMessageChunksBase64(msg.chatId, msg.id).getOrDefault("") else msg.mediaBase64
            if (b64.isNotBlank()) {
                videoFile = MediaUtils.writeBase64ToCacheFile(context, b64, "chat_vid_${msg.id}.mp4")
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { runCatching { voicePlayer?.release() } }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isMine) {
            AgoAvatar(
                photoBase64 = msg.senderPhotoBase64,
                contentDescription = msg.senderName,
                size = 30.dp,
                onLongPressOpenLightbox = onOpenLightbox
            )
            Spacer(Modifier.width(6.dp))
        }

        Surface(
            color = if (isMine) AgoLatte else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.widthIn(max = 270.dp)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                if (!isMine && msg.senderName.isNotBlank()) {
                    Text(msg.senderName, style = MaterialTheme.typography.labelSmall, color = AgoCaramel, fontWeight = FontWeight.Bold)
                }
                when (msg.messageType) {
                    "STICKER" -> Text(msg.text, fontSize = 42.sp)
                    "PHOTO" -> {
                        val bmp = remember(msg.mediaBase64) { MediaUtils.decodeBase64Bitmap(msg.mediaBase64) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenLightbox(msg.mediaBase64) }
                            )
                        }
                    }
                    "VIDEO" -> {
                        AgoVideoPlayer(
                            videoFile = videoFile,
                            onDoubleTapLike = {},
                            modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(14.dp))
                        )
                    }
                    "VOICE" -> {
                        val bars = remember(msg.waveform) {
                            msg.waveform.split(",").mapNotNull { it.toIntOrNull() }.ifEmpty { listOf(6, 12, 8, 16, 10, 14, 7, 11) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (playingVoice) {
                                        runCatching { voicePlayer?.stop(); voicePlayer?.release() }
                                        voicePlayer = null
                                        playingVoice = false
                                    } else {
                                        val b64 = msg.mediaBase64
                                        if (b64.isNotBlank()) {
                                            val f = File(context.cacheDir, "v_${msg.id}.m4a")
                                            runCatching {
                                                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                                                f.writeBytes(bytes)
                                                voicePlayer = MediaPlayer().apply {
                                                    setDataSource(f.absolutePath)
                                                    prepare()
                                                    setOnCompletionListener { playingVoice = false }
                                                    start()
                                                }
                                                playingVoice = true
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.size(38.dp).clip(CircleShape).background(AgoYellow)
                            ) {
                                Icon(if (playingVoice) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play Voice", tint = AgoEspresso)
                            }
                            Spacer(Modifier.width(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                bars.take(18).forEach { h ->
                                    Box(modifier = Modifier.width(3.dp).height(h.dp).clip(RoundedCornerShape(2.dp)).background(AgoCaramel))
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("${(msg.durationMs / 1000L).coerceAtLeast(1)}s", style = MaterialTheme.typography.labelSmall, color = AgoEspresso)
                        }
                    }
                    "FILE" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.InsertDriveFile, contentDescription = null, tint = AgoCaramel)
                            Spacer(Modifier.width(6.dp))
                            Text(msg.fileName.ifBlank { "File" }, style = MaterialTheme.typography.bodyMedium, color = AgoEspresso)
                        }
                    }
                    "POST_SHARE", "STORY_REPLY" -> {
                        Surface(color = AgoWhite, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(msg.sharedPostAuthor, style = MaterialTheme.typography.labelSmall, color = AgoCaramel, fontWeight = FontWeight.Bold)
                                val prev = remember(msg.sharedPostPreviewBase64) { MediaUtils.decodeBase64Bitmap(msg.sharedPostPreviewBase64) }
                                if (prev != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Image(
                                        bitmap = prev.asImageBitmap(),
                                        contentDescription = "Shared Post",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                }
                                if (msg.text.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = AgoEspresso)
                                }
                            }
                        }
                    }
                    else -> Text(msg.text, style = MaterialTheme.typography.bodyLarge, color = AgoEspresso)
                }
            }
        }
    }
}

@Composable
private fun CreateGroupDialog(
    friends: List<UserProfile>,
    onCreate: (String, String, List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var photoBase64 by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let {
            scope.launch {
                MediaUtils.compressUriToBase64(context, it, maxDim = 320)?.let { photoBase64 = it }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AgoAvatar(photoBase64 = photoBase64, contentDescription = "Group photo", size = 50.dp, ringColor = AgoCaramel, onLongPressOpenLightbox = {})
                    TextButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text("Group Photo", color = AgoCaramel)
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Group Name") }, singleLine = true)
                LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                    items(friends, key = { it.userId }) { f ->
                        val checked = f.userId in selectedIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedIds = if (checked) selectedIds - f.userId else selectedIds + f.userId
                            }
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text(f.fullName)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, photoBase64, selectedIds.toList()) },
                colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupSettingsSheet(
    vm: AgoViewModel,
    chat: ChatThread,
    myUid: String,
    allUsers: List<UserProfile>,
    onDeletedOrLeft: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val isAdmin = myUid in chat.adminUids
    val isMuted = myUid in chat.mutedByUids

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(chat.title, style = MaterialTheme.typography.titleLarge)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Mute Group Notifications")
                Switch(
                    checked = isMuted,
                    onCheckedChange = { scope.launch { vm.socialRepo.toggleMuteChat(chat) } }
                )
            }

            Text("Members (${chat.memberUids.size})", style = MaterialTheme.typography.titleMedium, color = AgoCaramel)
            LazyColumn(modifier = Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(chat.memberUids) { memberId ->
                    val user = allUsers.firstOrNull { it.userId == memberId }
                    val memberAdmin = memberId in chat.adminUids
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "${user?.fullName ?: memberId}${if (memberAdmin) " (Admin)" else ""}",
                            modifier = Modifier.weight(1f)
                        )
                        if (isAdmin && memberId != myUid) {
                            if (!memberAdmin) {
                                TextButton(onClick = {
                                    scope.launch {
                                        vm.socialRepo.updateGroupMembers(chat, chat.memberUids, chat.adminUids + memberId)
                                    }
                                }) { Text("Make Admin", color = AgoCaramel) }
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    vm.socialRepo.updateGroupMembers(chat, chat.memberUids - memberId, chat.adminUids - memberId)
                                }
                            }) { Text("Remove", color = AgoEspresso) }
                        }
                    }
                }
            }

            if (isAdmin) {
                val addable = allUsers.filter { it.userId !in chat.memberUids }
                if (addable.isNotEmpty()) {
                    Text("Add Member", style = MaterialTheme.typography.labelLarge, color = AgoCaramel)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(addable, key = { it.userId }) { u ->
                            AssistChip(
                                onClick = {
                                    scope.launch {
                                        vm.socialRepo.updateGroupMembers(chat, chat.memberUids + u.userId, chat.adminUids)
                                    }
                                },
                                label = { Text("+ ${u.fullName}") }
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    scope.launch {
                        vm.socialRepo.leaveGroup(chat)
                        onDeletedOrLeft()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AgoLatte, contentColor = AgoEspresso),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Leave Group") }

            if (isAdmin) {
                Button(
                    onClick = {
                        scope.launch {
                            vm.socialRepo.deleteGroup(chat.id)
                            onDeletedOrLeft()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Delete Group (Admin)") }
            }
        }
    }
}
