package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoVideoPlayer
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.AgoFilters
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun CameraAndUploadScreen(
    vm: AgoViewModel,
    myProfile: UserProfile,
    onOpenStoryStudio: (Uri?) -> Unit,
    onStartLiveStream: (String) -> Unit,
    onPublished: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { map ->
        hasCameraPerm = map[Manifest.permission.CAMERA] == true
    }

    var useFrontCamera by remember { mutableStateOf(false) }
    var isVideoMode by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableIntStateOf(0) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }

    var capturedPhotoFile by remember { mutableStateOf<File?>(null) }
    var capturedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFilter by remember { mutableStateOf("Original") }
    var caption by remember { mutableStateOf("") }
    var uploadProgress by remember { mutableStateOf<Float?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showLiveDialog by remember { mutableStateOf(false) }
    var liveTitle by remember { mutableStateOf("") }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let {
            val mime = context.contentResolver.getType(it) ?: ""
            if (mime.startsWith("video")) {
                capturedVideoUri = it
                capturedPhotoFile = null
            } else {
                scope.launch {
                    val b64 = MediaUtils.compressUriToBase64(context, it, maxDim = 900)
                    if (b64 != null) {
                        val f = MediaUtils.writeBase64ToCacheFile(context, b64, "picked_${System.currentTimeMillis()}.jpg")
                        capturedPhotoFile = f
                        capturedVideoUri = null
                    }
                }
            }
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordSeconds = 0
            while (isRecording && recordSeconds < 60) {
                delay(1000)
                recordSeconds++
            }
            if (recordSeconds >= 60 && isRecording) {
                activeRecording?.stop()
                isRecording = false
            }
        }
    }

    // Editor view once media is picked/captured
    if (capturedPhotoFile != null || capturedVideoUri != null) {
        val previewBmp = remember(capturedPhotoFile) {
            capturedPhotoFile?.let { android.graphics.BitmapFactory.decodeFile(it.absolutePath) }
        }
        val videoPreviewFile = remember(capturedVideoUri) {
            capturedVideoUri?.let { uri ->
                val f = File(context.cacheDir, "cam_vid_${System.currentTimeMillis()}.mp4")
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        f.outputStream().use { out -> input.copyTo(out) }
                    }
                    f
                }.getOrNull()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    capturedPhotoFile = null
                    capturedVideoUri = null
                }) {
                    Icon(Icons.Default.Close, contentDescription = "Retake")
                }
                Text(strings.createPost, style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    onOpenStoryStudio(capturedVideoUri ?: capturedPhotoFile?.let { Uri.fromFile(it) })
                }) {
                    Text(strings.storyStudio, color = AgoCaramel, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgoLatte),
                contentAlignment = Alignment.Center
            ) {
                if (previewBmp != null) {
                    Image(
                        bitmap = previewBmp.asImageBitmap(),
                        contentDescription = "Preview",
                        contentScale = ContentScale.Crop,
                        colorFilter = AgoFilters.colorFilterFor(selectedFilter),
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (videoPreviewFile != null) {
                    AgoVideoPlayer(
                        videoFile = videoPreviewFile,
                        onDoubleTapLike = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("Filters", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AgoFilters.all, key = { it.name }) { preset ->
                    val active = preset.name == selectedFilter
                    Surface(
                        color = if (active) AgoCaramel else AgoLatte,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.clickable {
                            SoundEffects.playClick()
                            selectedFilter = preset.name
                        }
                    ) {
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) AgoWhite else AgoEspresso,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it.take(1000) },
                placeholder = { Text(strings.captionPlaceholder) },
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().testTag("post_caption_input")
            )

            if (uploadProgress != null) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { uploadProgress ?: 0f },
                    color = AgoCaramel,
                    trackColor = AgoLatte,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                )
            }

            if (errorMsg != null) {
                Spacer(Modifier.height(8.dp))
                Text(errorMsg ?: "", color = AgoCaramel)
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = {
                    SoundEffects.playSend()
                    errorMsg = null
                    uploadProgress = 0.05f
                    scope.launch {
                        if (previewBmp != null) {
                            val filtered = AgoFilters.applyFilterToBitmap(previewBmp, selectedFilter)
                            val b64 = MediaUtils.encodeBitmapToBase64(filtered, maxDim = 820)
                            val res = vm.repo.createPost(
                                author = myProfile,
                                mediaType = "PHOTO",
                                mediaBase64 = b64,
                                chunks = emptyList(),
                                filterName = selectedFilter,
                                caption = caption,
                                durationSeconds = 0L,
                                onProgress = { uploadProgress = it }
                            )
                            uploadProgress = null
                            res.onSuccess {
                                capturedPhotoFile = null
                                onPublished()
                            }.onFailure { errorMsg = it.localizedMessage }
                        } else if (capturedVideoUri != null) {
                            val dur = MediaUtils.getVideoDurationSeconds(context, capturedVideoUri!!)
                            val (inlineB64, chunks) = MediaUtils.readUriToBase64Chunks(context, capturedVideoUri!!)
                            val res = vm.repo.createPost(
                                author = myProfile,
                                mediaType = "VIDEO",
                                mediaBase64 = inlineB64,
                                chunks = chunks,
                                filterName = selectedFilter,
                                caption = caption,
                                durationSeconds = dur.coerceIn(1L, 60L),
                                onProgress = { uploadProgress = it }
                            )
                            uploadProgress = null
                            res.onSuccess {
                                capturedVideoUri = null
                                onPublished()
                            }.onFailure { errorMsg = it.localizedMessage }
                        }
                    }
                },
                enabled = uploadProgress == null,
                colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("publish_post_button")
            ) {
                Text(strings.publishPost, style = MaterialTheme.typography.labelLarge)
            }
        }
        return
    }

    // Live Camera Viewfinder Screen
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AgoEspresso)
    ) {
        if (hasCameraPerm) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }
                },
                update = { previewView ->
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                    cameraProviderFuture.addListener({
                        runCatching {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val imgCap = ImageCapture.Builder().build()
                            val recorder = Recorder.Builder()
                                .setQualitySelector(QualitySelector.from(Quality.SD))
                                .build()
                            val vidCap = VideoCapture.withOutput(recorder)
                            imageCapture = imgCap
                            videoCapture = vidCap
                            val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap, vidCap)
                        }.onFailure { Log.e("Camera", "Bind failed", it) }
                    }, ContextCompat.getMainExecutor(context))
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = AgoYellow, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Allow Camera & Microphone to take photos, 60s videos, or start Live streams.",
                    color = AgoWhite,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text("Enable Camera")
                }
            }
        }

        // Top Bar Controls: Start Live + Story Studio + Flip Camera
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    SoundEffects.playClick()
                    showLiveDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("start_live_button")
            ) {
                Icon(Icons.Default.Sensors, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.startLive, fontWeight = FontWeight.Bold)
            }

            Surface(
                color = AgoEspresso.copy(alpha = 0.72f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.clickable {
                    SoundEffects.playClick()
                    onOpenStoryStudio(null)
                }
            ) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AgoYellow, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.storyStudio, color = AgoWhite, style = MaterialTheme.typography.labelLarge)
                }
            }

            IconButton(
                onClick = { useFrontCamera = !useFrontCamera },
                modifier = Modifier.size(48.dp).clip(CircleShape).background(AgoEspresso.copy(alpha = 0.65f))
            ) {
                Icon(Icons.Default.Cameraswitch, contentDescription = "Flip Camera", tint = AgoWhite)
            }
        }

        if (isRecording) {
            Surface(
                color = AgoYellow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 74.dp)
            ) {
                Text(
                    text = "REC ${recordSeconds}s / 60s",
                    color = AgoEspresso,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }

        // Bottom Capture Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(AgoEspresso.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Photo",
                    color = if (!isVideoMode) AgoYellow else AgoWhite,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { isVideoMode = false }.padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Text(
                    text = "Video (60s)",
                    color = if (isVideoMode) AgoYellow else AgoWhite,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { isVideoMode = true }.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        SoundEffects.playClick()
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(AgoEspresso.copy(alpha = 0.72f))
                        .testTag("camera_gallery_button")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = strings.gallery, tint = AgoWhite)
                }

                // Main Shutter Button (#FFD400)
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(AgoYellow)
                        .border(4.dp, AgoWhite, CircleShape)
                        .clickable {
                            SoundEffects.playCameraShutter()
                            if (!hasCameraPerm) {
                                permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                                return@clickable
                            }
                            if (!isVideoMode) {
                                val file = File(context.cacheDir, "cap_${System.currentTimeMillis()}.jpg")
                                val opts = ImageCapture.OutputFileOptions.Builder(file).build()
                                imageCapture?.takePicture(
                                    opts,
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(res: ImageCapture.OutputFileResults) {
                                            capturedPhotoFile = file
                                        }
                                        override fun onError(exc: ImageCaptureException) {
                                            errorMsg = exc.localizedMessage
                                        }
                                    }
                                )
                            } else {
                                if (isRecording) {
                                    activeRecording?.stop()
                                    isRecording = false
                                } else {
                                    val file = File(context.cacheDir, "rec_${System.currentTimeMillis()}.mp4")
                                    val fileOpts = FileOutputOptions.Builder(file).build()
                                    val rec = videoCapture?.output
                                        ?.prepareRecording(context, fileOpts)
                                        ?.apply {
                                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                                withAudioEnabled()
                                            }
                                        }
                                        ?.start(ContextCompat.getMainExecutor(context)) { event ->
                                            if (event is VideoRecordEvent.Finalize && !event.hasError()) {
                                                capturedVideoUri = Uri.fromFile(file)
                                            }
                                        }
                                    activeRecording = rec
                                    isRecording = true
                                }
                            }
                        }
                        .testTag("camera_shutter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRecording) {
                        Box(modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).background(AgoEspresso))
                    } else {
                        Icon(
                            imageVector = if (isVideoMode) Icons.Default.Videocam else Icons.Default.PhotoCamera,
                            contentDescription = "Capture",
                            tint = AgoEspresso,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(Modifier.size(52.dp))
            }
        }
    }

    if (showLiveDialog) {
        AlertDialog(
            onDismissRequest = { showLiveDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(strings.startLive) },
            text = {
                OutlinedTextField(
                    value = liveTitle,
                    onValueChange = { liveTitle = it.take(120) },
                    placeholder = { Text(strings.liveTitleHint) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLiveDialog = false
                        onStartLiveStream(liveTitle.ifBlank { "${myProfile.fullName} Live" })
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso)
                ) {
                    Text(strings.goLiveNow)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLiveDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}
