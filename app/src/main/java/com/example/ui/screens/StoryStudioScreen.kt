package com.example.ui.screens

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoVideoPlayer
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.AgoFilters
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

data class StoryTextItem(
    val id: Long,
    val text: String,
    val colorArgb: Long,
    val fontSizeSp: Float,
    val fontStyleIndex: Int, // 0=Rounded, 1=Bold, 2=Serif, 3=Mono
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

data class StoryStickerItem(
    val id: Long,
    val emoji: String,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

data class DrawingStroke(
    val points: List<Offset>,
    val colorArgb: Long,
    val strokeWidth: Float
)

enum class StudioTool { NONE, MUSIC, FILTERS, TEXT, STICKERS, DRAW, EDIT }

@Composable
fun StoryStudioScreen(
    vm: AgoViewModel,
    myProfile: UserProfile,
    initialUri: Uri?,
    onBack: () -> Unit,
    onPublished: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()

    var mediaUri by remember { mutableStateOf(initialUri) }
    var mediaIsVideo by remember { mutableStateOf(false) }
    var extraClipUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var activeSegmentIndex by remember { mutableIntStateOf(0) }
    var segments by remember { mutableStateOf(listOf(0f to 60f)) }

    var selectedFilter by remember { mutableStateOf("Original") }
    var rotationDegrees by remember { mutableFloatStateOf(0f) }
    var cropAspectLabel by remember { mutableStateOf("9:16") } // 9:16, 1:1, 4:5, 16:9
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var trimStart by remember { mutableFloatStateOf(0f) }
    var trimEnd by remember { mutableFloatStateOf(60f) }

    // Music
    var musicUri by remember { mutableStateOf<Uri?>(null) }
    var musicTitle by remember { mutableStateOf("") }
    var musicVolume by remember { mutableFloatStateOf(0.85f) }
    var musicTrimStart by remember { mutableFloatStateOf(0f) }
    var musicPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    // Text, Stickers, Poll, Question, Drawing
    var textItems by remember { mutableStateOf<List<StoryTextItem>>(emptyList()) }
    var stickerItems by remember { mutableStateOf<List<StoryStickerItem>>(emptyList()) }
    var strokes by remember { mutableStateOf<List<DrawingStroke>>(emptyList()) }
    var activeStrokePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var brushColorArgb by remember { mutableLongStateOf(0xFFFFFFFF) }
    var eraserMode by remember { mutableStateOf(false) }

    var pollQuestion by remember { mutableStateOf("") }
    var pollOptionA by remember { mutableStateOf("") }
    var pollOptionB by remember { mutableStateOf("") }
    var questionPrompt by remember { mutableStateOf("") }
    var highlightTitle by remember { mutableStateOf("") }

    var activeTool by remember { mutableStateOf(StudioTool.FILTERS) }
    var isPreviewMode by remember { mutableStateOf(false) }
    var showAddTextDialog by remember { mutableStateOf(false) }
    var showPollDialog by remember { mutableStateOf(false) }
    var showQuestionDialog by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaUri) {
        mediaUri?.let { uri ->
            val mime = context.contentResolver.getType(uri) ?: ""
            mediaIsVideo = mime.startsWith("video") || uri.toString().endsWith(".mp4")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { musicPlayer?.release() }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { mediaUri = it }
    }
    val mergeClipPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { extraClipUris = extraClipUris + it }
    }
    val cameraPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            scope.launch {
                val b64 = MediaUtils.encodeBitmapToBase64(bmp, maxDim = 900)
                val f = MediaUtils.writeBase64ToCacheFile(context, b64, "story_cam_${System.currentTimeMillis()}.jpg")
                f?.let { mediaUri = Uri.fromFile(it) }
            }
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            musicUri = it
            musicTitle = it.lastPathSegment?.substringAfterLast("/") ?: "Selected Song"
            runCatching {
                musicPlayer?.release()
                musicPlayer = MediaPlayer.create(context, it)?.apply {
                    setVolume(musicVolume, musicVolume)
                    isLooping = true
                    start()
                }
            }
        }
    }

    val photoBitmap = remember(mediaUri, mediaIsVideo) {
        if (mediaUri != null && !mediaIsVideo) {
            runCatching {
                context.contentResolver.openInputStream(mediaUri!!)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        } else null
    }
    val videoFile = remember(mediaUri, mediaIsVideo) {
        if (mediaUri != null && mediaIsVideo) {
            val f = File(context.cacheDir, "story_edit_${System.currentTimeMillis()}.mp4")
            runCatching {
                context.contentResolver.openInputStream(mediaUri!!)?.use { input ->
                    f.outputStream().use { out -> input.copyTo(out) }
                }
                f
            }.getOrNull()
        } else null
    }

    val aspectRatio = when (cropAspectLabel) {
        "1:1" -> 1f
        "4:5" -> 0.8f
        "16:9" -> 16f / 9f
        else -> 9f / 16f
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AgoEspresso)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = AgoWhite)
            }
            Text(strings.storyStudio, style = MaterialTheme.typography.titleLarge, color = AgoWhite)
            Row {
                IconButton(onClick = { isPreviewMode = !isPreviewMode }) {
                    Icon(
                        if (isPreviewMode) Icons.Default.Edit else Icons.Default.Visibility,
                        contentDescription = "Preview",
                        tint = AgoYellow
                    )
                }
                Button(
                    onClick = {
                        if (mediaUri == null && photoBitmap == null) {
                            errorMsg = "Choose a photo or video first"
                            return@Button
                        }
                        isPublishing = true
                        errorMsg = null
                        scope.launch {
                            val overlayJson = serializeOverlays(
                                textItems = textItems,
                                stickerItems = stickerItems,
                                strokes = strokes,
                                rotation = rotationDegrees,
                                crop = cropAspectLabel,
                                trimStart = trimStart,
                                trimEnd = trimEnd,
                                mergedCount = 1 + extraClipUris.size
                            )
                            val (inlineB64, chunks) = if (!mediaIsVideo && photoBitmap != null) {
                                val filtered = AgoFilters.applyFilterToBitmap(photoBitmap, selectedFilter, rotationDegrees)
                                MediaUtils.encodeBitmapToBase64(filtered, maxDim = 820) to emptyList()
                            } else if (mediaUri != null) {
                                MediaUtils.readUriToBase64Chunks(context, mediaUri!!)
                            } else "" to emptyList()

                            val res = vm.repo.createStory(
                                author = myProfile,
                                mediaType = if (mediaIsVideo) "VIDEO" else "PHOTO",
                                mediaBase64 = inlineB64,
                                chunks = chunks,
                                filterName = selectedFilter,
                                musicTitle = musicTitle,
                                musicVolume = musicVolume.toDouble(),
                                playbackSpeed = playbackSpeed.toDouble(),
                                overlayJson = overlayJson,
                                pollQuestion = pollQuestion,
                                pollOptionA = pollOptionA,
                                pollOptionB = pollOptionB,
                                questionPrompt = questionPrompt,
                                highlightTitle = highlightTitle.trim()
                            )
                            isPublishing = false
                            res.onSuccess {
                                runCatching { musicPlayer?.stop() }
                                onPublished()
                            }.onFailure { errorMsg = it.localizedMessage }
                        }
                    },
                    enabled = !isPublishing,
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("publish_story_button")
                ) {
                    Text(if (isPublishing) "..." else strings.publishStory, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Story Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(24.dp))
                    .background(AgoDarkCard)
                    .then(
                        if (!isPreviewMode && activeTool == StudioTool.DRAW) {
                            Modifier.pointerInput(brushColorArgb, eraserMode) {
                                detectDragGestures(
                                    onDragStart = { offset -> activeStrokePoints = listOf(offset) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activeStrokePoints = activeStrokePoints + change.position
                                    },
                                    onDragEnd = {
                                        if (activeStrokePoints.size > 1) {
                                            if (eraserMode) {
                                                if (strokes.isNotEmpty()) strokes = strokes.dropLast(1)
                                            } else {
                                                strokes = strokes + DrawingStroke(activeStrokePoints, brushColorArgb, 10f)
                                            }
                                        }
                                        activeStrokePoints = emptyList()
                                    }
                                )
                            }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (photoBitmap != null) {
                    Image(
                        bitmap = photoBitmap.asImageBitmap(),
                        contentDescription = "Story Canvas",
                        contentScale = ContentScale.Crop,
                        colorFilter = AgoFilters.colorFilterFor(selectedFilter),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(rotationZ = rotationDegrees)
                    )
                } else if (videoFile != null) {
                    AgoVideoPlayer(
                        videoFile = videoFile,
                        playbackSpeed = playbackSpeed,
                        onDoubleTapLike = {},
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(rotationZ = rotationDegrees)
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AgoYellow, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { cameraPhotoPicker.launch(null) },
                                colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                            ) { Text(strings.camera) }
                            OutlinedButton(onClick = {
                                mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }) { Text(strings.gallery, color = AgoWhite) }
                        }
                    }
                }

                // Pen Drawing Layer
                Canvas(modifier = Modifier.fillMaxSize()) {
                    strokes.forEach { stroke ->
                        val p = Path()
                        stroke.points.forEachIndexed { idx, pt ->
                            if (idx == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
                        }
                        drawPath(
                            path = p,
                            color = Color(stroke.colorArgb),
                            style = Stroke(width = stroke.strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    if (activeStrokePoints.size > 1 && !eraserMode) {
                        val p = Path()
                        activeStrokePoints.forEachIndexed { idx, pt ->
                            if (idx == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
                        }
                        drawPath(
                            path = p,
                            color = Color(brushColorArgb),
                            style = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }

                // Draggable Text Overlays
                textItems.forEach { item ->
                    val family = when (item.fontStyleIndex) {
                        2 -> FontFamily.Serif
                        3 -> FontFamily.Monospace
                        else -> FontFamily.SansSerif
                    }
                    Text(
                        text = item.text,
                        color = Color(item.colorArgb),
                        fontSize = item.fontSizeSp.sp,
                        fontWeight = if (item.fontStyleIndex == 1) FontWeight.ExtraBold else FontWeight.Bold,
                        fontFamily = family,
                        modifier = Modifier
                            .offset { IntOffset(item.offsetX.roundToInt(), item.offsetY.roundToInt()) }
                            .pointerInput(item.id, isPreviewMode) {
                                if (!isPreviewMode) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        textItems = textItems.map {
                                            if (it.id == item.id) it.copy(offsetX = it.offsetX + drag.x, offsetY = it.offsetY + drag.y)
                                            else it
                                        }
                                    }
                                }
                            }
                            .background(AgoEspresso.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                // Draggable Stickers / Emojis / GIFs
                stickerItems.forEach { st ->
                    Text(
                        text = st.emoji,
                        fontSize = 38.sp,
                        modifier = Modifier
                            .offset { IntOffset(st.offsetX.roundToInt(), st.offsetY.roundToInt()) }
                            .pointerInput(st.id, isPreviewMode) {
                                if (!isPreviewMode) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        stickerItems = stickerItems.map {
                                            if (it.id == st.id) it.copy(offsetX = it.offsetX + drag.x, offsetY = it.offsetY + drag.y)
                                            else it
                                        }
                                    }
                                }
                            }
                    )
                }

                // Music Badge
                if (musicTitle.isNotBlank()) {
                    Surface(
                        color = AgoEspresso.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = AgoYellow, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(musicTitle, color = AgoWhite, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Poll Preview Card
                if (pollQuestion.isNotBlank()) {
                    Surface(
                        color = AgoWhite.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth(0.86f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(pollQuestion, color = AgoEspresso, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(color = AgoLatte, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                                    Text(pollOptionA.ifBlank { "Yes" }, color = AgoEspresso, modifier = Modifier.padding(8.dp))
                                }
                                Surface(color = AgoLatte, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                                    Text(pollOptionB.ifBlank { "No" }, color = AgoEspresso, modifier = Modifier.padding(8.dp))
                                }
                            }
                        }
                    }
                }

                // Question Prompt Preview
                if (questionPrompt.isNotBlank()) {
                    Surface(
                        color = AgoLatte.copy(alpha = 0.95f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.align(Alignment.Center).padding(top = 120.dp).fillMaxWidth(0.82f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(questionPrompt, color = AgoEspresso, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Surface(color = AgoWhite, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Text("Ask me...", color = AgoCaramel, modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                }
            }
        }

        if (errorMsg != null) {
            Text(errorMsg ?: "", color = AgoYellow, modifier = Modifier.padding(horizontal = 16.dp))
        }

        if (!isPreviewMode) {
            // Tool Selector Bar
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { ToolPill("Music", Icons.Default.MusicNote, activeTool == StudioTool.MUSIC) { activeTool = StudioTool.MUSIC } }
                item { ToolPill("Filters", Icons.Default.AutoFixHigh, activeTool == StudioTool.FILTERS) { activeTool = StudioTool.FILTERS } }
                item { ToolPill("Text", Icons.Default.TextFields, activeTool == StudioTool.TEXT) { activeTool = StudioTool.TEXT; showAddTextDialog = true } }
                item { ToolPill("Stickers/GIF", Icons.Default.EmojiEmotions, activeTool == StudioTool.STICKERS) { activeTool = StudioTool.STICKERS } }
                item { ToolPill("Poll", Icons.Default.Poll, false) { showPollDialog = true } }
                item { ToolPill("Question", Icons.Default.QuestionAnswer, false) { showQuestionDialog = true } }
                item { ToolPill("Draw", Icons.Default.Brush, activeTool == StudioTool.DRAW) { activeTool = StudioTool.DRAW } }
                item { ToolPill("Edit/Trim", Icons.Default.ContentCut, activeTool == StudioTool.EDIT) { activeTool = StudioTool.EDIT } }
            }

            // Active Tool Controls Panel
            Surface(
                color = AgoDarkSurface,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp).verticalScroll(rememberScrollState()).heightIn(max = 185.dp)) {
                    when (activeTool) {
                        StudioTool.FILTERS -> {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(AgoFilters.all, key = { it.name }) { preset ->
                                    val selected = preset.name == selectedFilter
                                    Surface(
                                        color = if (selected) AgoCaramel else AgoDarkCard,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.clickable { selectedFilter = preset.name }
                                    ) {
                                        Text(preset.name, color = AgoWhite, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = highlightTitle,
                                onValueChange = { highlightTitle = it.take(40) },
                                label = { Text("Save as Highlight (optional)", color = AgoLatte) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        StudioTool.MUSIC -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                                ) {
                                    Text("Pick Song")
                                }
                                Text(musicTitle.ifBlank { "No song selected" }, color = AgoWhite, modifier = Modifier.weight(1f))
                            }
                            Text("Volume: ${(musicVolume * 100).roundToInt()}%", color = AgoLatte, style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = musicVolume,
                                onValueChange = {
                                    musicVolume = it
                                    runCatching { musicPlayer?.setVolume(it, it) }
                                },
                                colors = SliderDefaults.colors(thumbColor = AgoYellow, activeTrackColor = AgoCaramel)
                            )
                            Text("Trim Start: ${musicTrimStart.roundToInt()}s", color = AgoLatte, style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = musicTrimStart,
                                onValueChange = {
                                    musicTrimStart = it
                                    runCatching { musicPlayer?.seekTo((it * 1000).toInt()) }
                                },
                                valueRange = 0f..60f,
                                colors = SliderDefaults.colors(thumbColor = AgoYellow, activeTrackColor = AgoCaramel)
                            )
                        }
                        StudioTool.STICKERS -> {
                            val stickers = listOf("☕", "✨", "🤎", "🔥", "🎶", "🥐", "☀️", "📸", "🎉", "🌟", "GIF:☕", "GIF:✨")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(stickers) { emoji ->
                                    Surface(
                                        color = AgoDarkCard,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.clickable {
                                            stickerItems = stickerItems + StoryStickerItem(System.currentTimeMillis(), emoji)
                                        }
                                    ) {
                                        Text(emoji, fontSize = 24.sp, color = AgoWhite, modifier = Modifier.padding(10.dp))
                                    }
                                }
                            }
                        }
                        StudioTool.DRAW -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                val palette = listOf(0xFFFFFFFF, 0xFFFFD400, 0xFFC9A87C, 0xFFE8D5C0, 0xFF4A2F1D, 0xFFFFE3EC)
                                palette.forEach { argb ->
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(2.dp, if (!eraserMode && brushColorArgb == argb) AgoYellow else Color.Transparent, CircleShape)
                                            .clickable {
                                                eraserMode = false
                                                brushColorArgb = argb
                                            }
                                    )
                                }
                                OutlinedButton(onClick = { eraserMode = !eraserMode }) {
                                    Text(if (eraserMode) "Eraser ON" else "Eraser", color = AgoWhite)
                                }
                                TextButton(onClick = { if (strokes.isNotEmpty()) strokes = strokes.dropLast(1) }) {
                                    Text("Undo", color = AgoYellow)
                                }
                            }
                        }
                        StudioTool.EDIT -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0.5f, 1f, 1.5f, 2f).forEach { spd ->
                                    Surface(
                                        color = if (playbackSpeed == spd) AgoCaramel else AgoDarkCard,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.clickable { playbackSpeed = spd }
                                    ) {
                                        Text("${spd}x", color = AgoWhite, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                                    }
                                }
                                Surface(
                                    color = AgoDarkCard,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.clickable { rotationDegrees = (rotationDegrees + 90f) % 360f }
                                ) {
                                    Text("Rotate 90°", color = AgoWhite, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("9:16", "1:1", "4:5", "16:9").forEach { ratio ->
                                    Surface(
                                        color = if (cropAspectLabel == ratio) AgoCaramel else AgoDarkCard,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.clickable { cropAspectLabel = ratio }
                                    ) {
                                        Text(ratio, color = AgoWhite, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                                    }
                                }
                                TextButton(onClick = {
                                    mergeClipPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                }) {
                                    Text("+Merge (${1 + extraClipUris.size})", color = AgoYellow)
                                }
                            }
                            Text("Trim: ${trimStart.roundToInt()}s – ${trimEnd.roundToInt()}s", color = AgoLatte, style = MaterialTheme.typography.labelSmall)
                            RangeSlider(
                                value = trimStart..trimEnd,
                                onValueChange = { range ->
                                    trimStart = range.start
                                    trimEnd = range.endInclusive
                                },
                                valueRange = 0f..60f,
                                colors = SliderDefaults.colors(thumbColor = AgoYellow, activeTrackColor = AgoCaramel)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    val mid = (trimStart + trimEnd) / 2f
                                    segments = listOf(trimStart to mid, mid to trimEnd)
                                }) { Text("Split Clip (${segments.size})", color = AgoYellow) }
                                if (segments.size > 1) {
                                    TextButton(onClick = {
                                        segments = segments.filterIndexed { i, _ -> i != activeSegmentIndex }.ifEmpty { listOf(0f to 60f) }
                                        activeSegmentIndex = 0
                                    }) { Text("Delete Part", color = AgoLatte) }
                                }
                            }
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    if (showAddTextDialog) {
        var draft by remember { mutableStateOf("") }
        var colorArgb by remember { mutableLongStateOf(0xFFFFFFFF) }
        var fontIdx by remember { mutableIntStateOf(0) }
        var fontSize by remember { mutableFloatStateOf(24f) }

        AlertDialog(
            onDismissRequest = { showAddTextDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Add Story Text") },
            text = {
                Column {
                    OutlinedTextField(value = draft, onValueChange = { draft = it }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0xFFFFFFFF, 0xFFFFD400, 0xFFC9A87C, 0xFF4A2F1D, 0xFFFFE3EC).forEach { c ->
                            Box(
                                modifier = Modifier.size(28.dp).clip(CircleShape).background(Color(c))
                                    .border(2.dp, if (colorArgb == c) AgoCaramel else AgoLatte, CircleShape)
                                    .clickable { colorArgb = c }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Rounded", "Bold", "Serif", "Mono").forEachIndexed { idx, label ->
                            FilterChip(selected = fontIdx == idx, onClick = { fontIdx = idx }, label = { Text(label) })
                        }
                    }
                    Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 16f..46f)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (draft.isNotBlank()) {
                            textItems = textItems + StoryTextItem(System.currentTimeMillis(), draft, colorArgb, fontSize, fontIdx)
                        }
                        showAddTextDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddTextDialog = false }) { Text(strings.cancel) } }
        )
    }

    if (showPollDialog) {
        AlertDialog(
            onDismissRequest = { showPollDialog = false },
            title = { Text("Add Poll") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pollQuestion, onValueChange = { pollQuestion = it }, label = { Text("Question") })
                    OutlinedTextField(value = pollOptionA, onValueChange = { pollOptionA = it }, label = { Text("Option 1") })
                    OutlinedTextField(value = pollOptionB, onValueChange = { pollOptionB = it }, label = { Text("Option 2") })
                }
            },
            confirmButton = {
                Button(
                    onClick = { showPollDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                ) { Text("Save Poll") }
            }
        )
    }

    if (showQuestionDialog) {
        AlertDialog(
            onDismissRequest = { showQuestionDialog = false },
            title = { Text("Add Question Sticker") },
            text = {
                OutlinedTextField(value = questionPrompt, onValueChange = { questionPrompt = it }, label = { Text("Prompt (e.g. Ask me anything)") })
            },
            confirmButton = {
                Button(
                    onClick = { showQuestionDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                ) { Text("Save") }
            }
        )
    }
}

@Composable
private fun ToolPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) AgoCaramel else AgoDarkCard,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.clickable { onClick() }
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = label, tint = AgoWhite, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = AgoWhite, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun serializeOverlays(
    textItems: List<StoryTextItem>,
    stickerItems: List<StoryStickerItem>,
    strokes: List<DrawingStroke>,
    rotation: Float,
    crop: String,
    trimStart: Float,
    trimEnd: Float,
    mergedCount: Int
): String {
    val root = JSONObject()
    root.put("rotation", rotation.toDouble())
    root.put("crop", crop)
    root.put("trimStart", trimStart.toDouble())
    root.put("trimEnd", trimEnd.toDouble())
    root.put("mergedCount", mergedCount)
    val textsArr = JSONArray()
    textItems.forEach { t ->
        textsArr.put(JSONObject().apply {
            put("text", t.text)
            put("color", t.colorArgb)
            put("size", t.fontSizeSp.toDouble())
            put("x", t.offsetX.toDouble())
            put("y", t.offsetY.toDouble())
        })
    }
    root.put("texts", textsArr)
    val stickersArr = JSONArray()
    stickerItems.forEach { s ->
        stickersArr.put(JSONObject().apply {
            put("emoji", s.emoji)
            put("x", s.offsetX.toDouble())
            put("y", s.offsetY.toDouble())
        })
    }
    root.put("stickers", stickersArr)
    root.put("strokesCount", strokes.size)
    return root.toString()
}
