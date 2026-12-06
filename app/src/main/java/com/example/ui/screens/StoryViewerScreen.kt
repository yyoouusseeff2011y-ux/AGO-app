package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChatThread
import com.example.data.model.Story
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoAvatar
import com.example.ui.components.AgoVideoPlayer
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.AgoFilters
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryViewerScreen(
    vm: AgoViewModel,
    authorId: String,
    myProfile: UserProfile,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenLightbox: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val allStories by vm.stories.collectAsState()

    val now = System.currentTimeMillis()
    val authorStories = remember(allStories, authorId) {
        allStories.filter { it.authorId == authorId && (it.expiresAtMs > now || it.highlightTitle.isNotBlank()) }
            .sortedBy { it.createdAt?.toDate()?.time ?: 0L }
    }

    var currentIndex by remember { mutableIntStateOf(0) }
    var replyText by remember { mutableStateOf("") }
    var questionAnswer by remember { mutableStateOf("") }
    var showViewersSheet by remember { mutableStateOf(false) }
    var reacted by remember { mutableStateOf(false) }

    if (authorStories.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().background(AgoEspresso),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Story expired or unavailable", color = AgoWhite)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                ) { Text("Back") }
            }
        }
        return
    }

    val story: Story = authorStories[currentIndex.coerceIn(0, authorStories.lastIndex)]
    val isMine = story.authorId == myProfile.userId

    LaunchedEffect(story.id) {
        reacted = false
        vm.markStoryLocallyViewed(story.id)
        if (!isMine) {
            vm.repo.markStoryViewed(story.id, myProfile)
        }
    }

    var videoFile by remember(story.id) { mutableStateOf<File?>(null) }
    LaunchedEffect(story.id, story.mediaType) {
        if (story.mediaType == "VIDEO") {
            val b64 = if (story.hasChunks) vm.repo.loadStoryChunksBase64(story.id).getOrDefault("") else story.mediaBase64
            if (b64.isNotBlank()) {
                videoFile = MediaUtils.writeBase64ToCacheFile(context, b64, "story_${story.id}.mp4")
            }
        }
    }

    val overlayObj = remember(story.overlayJson) {
        runCatching { JSONObject(story.overlayJson) }.getOrNull()
    }
    val rotation = (overlayObj?.optDouble("rotation", 0.0) ?: 0.0).toFloat()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(currentIndex, authorStories.size) {
                detectTapGestures { offset ->
                    if (offset.x < size.width * 0.3f) {
                        if (currentIndex > 0) currentIndex-- else onBack()
                    } else {
                        if (currentIndex < authorStories.lastIndex) currentIndex++ else onBack()
                    }
                }
            }
    ) {
        if (story.mediaType == "VIDEO") {
            AgoVideoPlayer(
                videoFile = videoFile,
                playbackSpeed = story.playbackSpeed.toFloat(),
                onDoubleTapLike = {
                    SoundEffects.playLikePop(context)
                    reacted = true
                    scope.launch { vm.repo.reactStoryHeart(story.id, myProfile) }
                },
                modifier = Modifier.fillMaxSize().graphicsLayer(rotationZ = rotation)
            )
        } else {
            val bmp = remember(story.mediaBase64) { MediaUtils.decodeBase64Bitmap(story.mediaBase64) }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Story",
                    contentScale = ContentScale.Crop,
                    colorFilter = AgoFilters.colorFilterFor(story.filterName),
                    modifier = Modifier.fillMaxSize().graphicsLayer(rotationZ = rotation)
                )
            }
        }

        // Render saved text & sticker overlays
        overlayObj?.optJSONArray("texts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                Text(
                    text = item.optString("text"),
                    color = Color(item.optLong("color", 0xFFFFFFFF)),
                    fontSize = item.optDouble("size", 24.0).toFloat().sp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(item.optDouble("x", 0.0).roundToInt(), item.optDouble("y", 0.0).roundToInt())
                        }
                )
            }
        }
        overlayObj?.optJSONArray("stickers")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                Text(
                    text = item.optString("emoji"),
                    fontSize = 38.sp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(item.optDouble("x", 0.0).roundToInt(), item.optDouble("y", 0.0).roundToInt())
                        }
                )
            }
        }

        // Top Progress + Author Bar
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                authorStories.forEachIndexed { idx, _ ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (idx <= currentIndex) AgoCaramel else AgoWhite.copy(alpha = 0.35f))
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AgoAvatar(
                        photoBase64 = story.authorPhotoBase64,
                        contentDescription = story.authorUsername,
                        size = 40.dp,
                        ringColor = AgoCaramel,
                        onLongPressOpenLightbox = onOpenLightbox
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(story.authorName, color = AgoWhite, style = MaterialTheme.typography.titleMedium)
                        if (story.musicTitle.isNotBlank()) {
                            Text("♪ ${story.musicTitle}", color = AgoYellow, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = AgoWhite)
                }
            }
        }

        // Interactive Poll / Question Stickers
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (story.pollQuestion.isNotBlank()) {
                Surface(color = AgoWhite.copy(alpha = 0.94f), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(story.pollQuestion, color = AgoEspresso, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { scope.launch { vm.repo.voteStoryPoll(story.id, true) } },
                                colors = ButtonDefaults.buttonColors(containerColor = AgoLatte, contentColor = AgoEspresso),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("${story.pollOptionA.ifBlank { "Yes" }} (${story.pollVotesA})")
                            }
                            Button(
                                onClick = { scope.launch { vm.repo.voteStoryPoll(story.id, false) } },
                                colors = ButtonDefaults.buttonColors(containerColor = AgoLatte, contentColor = AgoEspresso),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("${story.pollOptionB.ifBlank { "No" }} (${story.pollVotesB})")
                            }
                        }
                    }
                }
            }

            if (story.questionPrompt.isNotBlank() && !isMine) {
                Surface(color = AgoLatte.copy(alpha = 0.95f), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = questionAnswer,
                            onValueChange = { questionAnswer = it },
                            placeholder = { Text(story.questionPrompt) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (questionAnswer.isNotBlank()) {
                                    val ans = questionAnswer
                                    questionAnswer = ""
                                    scope.launch { vm.repo.answerStoryQuestion(story.id, myProfile, ans) }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                        ) { Text(strings.send) }
                    }
                }
            }

            if (isMine) {
                Surface(
                    color = AgoEspresso.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().clickable { showViewersSheet = true }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, tint = AgoYellow)
                        Spacer(Modifier.width(8.dp))
                        Text("Viewers (${story.viewersCount})", color = AgoWhite, style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        placeholder = { Text("Reply to story...", color = AgoLatte) },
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
                            if (replyText.isNotBlank()) {
                                SoundEffects.playSend()
                                val text = replyText
                                replyText = ""
                                scope.launch {
                                    vm.socialRepo.openOrCreateDirectChat(story.authorId).onSuccess { chatId ->
                                        val thread = ChatThread(
                                            id = chatId,
                                            chatType = "DIRECT",
                                            memberUids = listOf(myProfile.userId, story.authorId).sorted()
                                        )
                                        vm.socialRepo.sendMessage(
                                            chat = thread,
                                            sender = myProfile,
                                            messageType = "STORY_REPLY",
                                            text = text,
                                            sharedPostPreviewBase64 = if (story.mediaType == "PHOTO") story.mediaBase64 else "",
                                            sharedPostAuthor = "@${story.authorUsername}"
                                        )
                                        onOpenChat(chatId)
                                    }
                                }
                            }
                        },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(AgoYellow)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.send, tint = AgoEspresso)
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            SoundEffects.playLikePop(context)
                            reacted = true
                            scope.launch { vm.repo.reactStoryHeart(story.id, myProfile) }
                        },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(AgoEspresso.copy(alpha = 0.7f))
                    ) {
                        Icon(
                            Icons.Filled.Favorite,
                            contentDescription = "Heart Reaction",
                            tint = if (reacted) AgoCaramel else AgoWhite
                        )
                    }
                }
            }
        }
    }

    if (showViewersSheet) {
        val viewers by vm.repo.observeStoryViewers(story.id).collectAsState(initial = emptyList())
        val responses by vm.repo.observeStoryResponses(story.id).collectAsState(initial = emptyList())
        ModalBottomSheet(onDismissRequest = { showViewersSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(max = 440.dp)) {
                Text("Story Viewers (${viewers.size})", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(viewers, key = { it.viewerId }) { viewer ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            AgoAvatar(
                                photoBase64 = viewer.viewerPhotoBase64,
                                contentDescription = viewer.viewerName,
                                size = 38.dp,
                                onLongPressOpenLightbox = onOpenLightbox
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(viewer.viewerName.ifBlank { viewer.viewerUsername }, modifier = Modifier.weight(1f))
                            if (viewer.reactedHeart) {
                                Icon(Icons.Filled.Favorite, contentDescription = "Heart", tint = AgoCaramel)
                            }
                        }
                    }
                    if (responses.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(10.dp))
                            Text("Question Responses", style = MaterialTheme.typography.titleMedium, color = AgoCaramel)
                        }
                        items(responses, key = { it.id }) { resp ->
                            Surface(color = AgoLatte, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(resp.responderName, style = MaterialTheme.typography.labelLarge, color = AgoEspresso)
                                    Text(resp.text, style = MaterialTheme.typography.bodyMedium, color = AgoEspresso)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
