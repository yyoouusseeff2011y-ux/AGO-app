package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.localization.LocalAgoStrings
import com.example.localization.SupportedLanguages
import com.example.ui.theme.*
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AgoAvatar(
    photoBase64: String,
    contentDescription: String,
    size: Dp = 44.dp,
    ringColor: Color? = null,
    ringWidth: Dp = 2.dp,
    onClick: (() -> Unit)? = null,
    onLongPressOpenLightbox: (String) -> Unit
) {
    val view = LocalView.current
    val bitmap = remember(photoBase64) { MediaUtils.decodeBase64Bitmap(photoBase64) }
    val boxModifier = Modifier
        .size(size)
        .then(
            if (ringColor != null) Modifier.border(ringWidth, ringColor, CircleShape).padding(3.dp)
            else Modifier
        )
        .clip(CircleShape)
        .background(AgoLatte)
        .combinedClickable(
            onClick = {
                SoundEffects.playClick(view)
                onClick?.invoke()
            },
            onLongClick = {
                SoundEffects.playClick(view)
                onLongPressOpenLightbox(photoBase64)
            }
        )

    Box(modifier = boxModifier, contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.ago_logo),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun FullscreenPhotoLightbox(
    photoBase64: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val bitmap = remember(photoBase64) {
        MediaUtils.decodeBase64Bitmap(photoBase64)
            ?: BitmapFactory.decodeResource(context.resources, R.drawable.ago_logo)
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var dragDismissOffset by remember { mutableFloatStateOf(0f) }
    var savedBanner by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, dragAmount ->
                            if (scale <= 1.05f && dragAmount > 0) {
                                dragDismissOffset += dragAmount
                            }
                        },
                        onDragEnd = {
                            if (dragDismissOffset > 180f) onDismiss() else dragDismissOffset = 0f
                        }
                    )
                }
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Fullscreen profile photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY + dragDismissOffset
                    )
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = nextScale
                            if (nextScale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f; offsetX = 0f; offsetY = 0f
                                } else {
                                    scale = 2.4f
                                }
                            }
                        )
                    }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = AgoWhite)
                }

                Button(
                    onClick = {
                        scope.launch {
                            val ok = MediaUtils.saveBitmapToGallery(
                                context,
                                bitmap,
                                "AGO_${System.currentTimeMillis()}"
                            )
                            if (ok) savedBanner = true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("lightbox_save_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            }

            AnimatedVisibility(
                visible = savedBanner,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 32.dp)
            ) {
                Surface(
                    color = AgoCaramel,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = strings.savedToGallery,
                        color = AgoWhite,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DoubleTapHeartOverlay(
    triggerKey: Int,
    modifier: Modifier = Modifier
) {
    if (triggerKey <= 0) return
    val scale = remember(triggerKey) { Animatable(0.2f) }
    val alpha = remember(triggerKey) { Animatable(1f) }
    val burst = remember(triggerKey) { Animatable(0f) }

    LaunchedEffect(triggerKey) {
        scale.animateTo(1.35f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        burst.animateTo(1f, tween(380))
        scale.animateTo(1.0f, tween(140))
        alpha.animateTo(0f, tween(260))
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Radiating light brown #C9A87C particles
        for (i in 0 until 8) {
            val angle = Math.toRadians((i * 45).toDouble())
            val dist = 68f * burst.value
            val dx = (cos(angle) * dist).dp
            val dy = (sin(angle) * dist).dp
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = null,
                tint = AgoCaramel.copy(alpha = alpha.value * 0.85f),
                modifier = Modifier
                    .offset(x = dx, y = dy)
                    .size((18 * (1f - burst.value * 0.4f)).dp)
            )
        }
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = null,
            tint = AgoCaramel.copy(alpha = alpha.value),
            modifier = Modifier
                .size(96.dp)
                .graphicsLayer(scaleX = scale.value, scaleY = scale.value)
        )
    }
}

@Composable
fun AgoVideoPlayer(
    videoFile: File?,
    playbackSpeed: Float = 1f,
    onDoubleTapLike: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var muted by remember { mutableStateOf(true) }

    val exoPlayer = remember(videoFile?.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            if (videoFile != null && videoFile.exists()) {
                setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(videoFile)))
                prepare()
                playWhenReady = true
            }
        }
    }

    LaunchedEffect(muted) {
        exoPlayer.volume = if (muted) 0f else 1f
    }

    LaunchedEffect(playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed.coerceIn(0.5f, 2f))
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { muted = !muted },
                    onDoubleTap = { onDoubleTapLike() }
                )
            }
    ) {
        if (videoFile != null && videoFile.exists()) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player != exoPlayer) view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AgoLatte),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AgoCaramel)
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(AgoEspresso.copy(alpha = 0.65f))
                .clickable { muted = !muted },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (muted) "Unmute" else "Mute",
                tint = AgoWhite,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

enum class AgoTab { HOME, SEARCH, CAMERA, MESSAGES, PROFILE }

@Composable
fun AgoBottomBar(
    currentTab: AgoTab,
    unreadMessagesCount: Int,
    onSelectTab: (AgoTab) -> Unit
) {
    val view = LocalView.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 10.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    SoundEffects.playClick(view)
                    onSelectTab(AgoTab.HOME)
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("nav_home")
            ) {
                Icon(
                    imageVector = if (currentTab == AgoTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                    contentDescription = "Home",
                    tint = if (currentTab == AgoTab.HOME) AgoCaramel else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.size(28.dp)
                )
            }

            IconButton(
                onClick = {
                    SoundEffects.playClick(view)
                    onSelectTab(AgoTab.SEARCH)
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("nav_search")
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Search",
                    tint = if (currentTab == AgoTab.SEARCH) AgoCaramel else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.size(28.dp)
                )
            }

            // Big center floating bright yellow #FFD400 Camera button ONLY
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .shadow(8.dp, CircleShape, ambientColor = AgoCaramel, spotColor = AgoCaramel)
                    .clip(CircleShape)
                    .background(AgoYellow)
                    .clickable {
                        SoundEffects.playCameraShutter()
                        onSelectTab(AgoTab.CAMERA)
                    }
                    .testTag("nav_camera"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PhotoCamera,
                    contentDescription = "Camera",
                    tint = AgoEspresso,
                    modifier = Modifier.size(28.dp)
                )
            }

            Box(contentAlignment = Alignment.TopEnd) {
                IconButton(
                    onClick = {
                        SoundEffects.playOpenChat()
                        onSelectTab(AgoTab.MESSAGES)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("nav_messages")
                ) {
                    Icon(
                        imageVector = if (currentTab == AgoTab.MESSAGES) Icons.Filled.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                        contentDescription = "Messages",
                        tint = if (currentTab == AgoTab.MESSAGES) AgoCaramel else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.size(26.dp)
                    )
                }
                if (unreadMessagesCount > 0) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp, end = 6.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(AgoCaramel),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = unreadMessagesCount.coerceAtMost(99).toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = AgoWhite,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            IconButton(
                onClick = {
                    SoundEffects.playClick(view)
                    onSelectTab(AgoTab.PROFILE)
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("nav_profile")
            ) {
                Icon(
                    imageVector = if (currentTab == AgoTab.PROFILE) Icons.Filled.Person else Icons.Outlined.PersonOutline,
                    contentDescription = "Profile",
                    tint = if (currentTab == AgoTab.PROFILE) AgoCaramel else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
fun AgoTopHeader(
    onOpenLanguagePicker: () -> Unit,
    onOpenBluetoothShare: () -> Unit,
    onOpenCallsHistory: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val view = LocalView.current
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.ago_logo),
                    contentDescription = "AGO Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "AGO",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                // Tiny soft pink decoration (#FFE3EC ONLY for tiny soft decorations)
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(AgoSoftPink)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        SoundEffects.playClick(view)
                        onOpenLanguagePicker()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("header_language_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = "Language",
                        tint = AgoCaramel
                    )
                }

                IconButton(
                    onClick = {
                        SoundEffects.playShare()
                        onOpenBluetoothShare()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("header_bluetooth_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bluetooth,
                        contentDescription = "Share AGO via Bluetooth",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                IconButton(
                    onClick = {
                        SoundEffects.playClick(view)
                        onOpenCallsHistory()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("header_calls_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Call,
                        contentDescription = "Calls",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                IconButton(
                    onClick = {
                        SoundEffects.playClick(view)
                        onOpenSettings()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("header_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    }
}

@Composable
fun LanguagePickerDialog(
    currentCode: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAgoStrings.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.language,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SupportedLanguages) { lang ->
                        val selected = lang.code == currentCode
                        Surface(
                            color = if (selected) AgoLatte else MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    SoundEffects.playClick()
                                    onSelect(lang.code)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = lang.nativeName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (lang.isRtl) "${lang.englishName} (RTL)" else lang.englishName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AgoCaramel
                                    )
                                }
                                if (selected) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = AgoCaramel)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
