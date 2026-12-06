package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoAvatar
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

@Composable
fun QrCodeScreen(
    vm: AgoViewModel,
    myProfile: UserProfile,
    onBack: () -> Unit,
    onScannedOpenChat: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableIntStateOf(0) } // 0 = My QR, 1 = Scan QR
    var scanModeCamera by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isHandlingScan by remember { mutableStateOf(false) }

    val qrPayload = "AGO_UID:${myProfile.userId}"
    val qrBitmap = remember(qrPayload) { MediaUtils.generateQrBitmap(qrPayload, 560) }

    fun handleQrPayload(raw: String) {
        if (isHandlingScan) return
        val targetUid = raw.removePrefix("AGO_UID:").trim()
        if (targetUid.isBlank() || targetUid == myProfile.userId) {
            statusMessage = if (targetUid == myProfile.userId) "That is your own AGO QR code!" else "Invalid QR code"
            return
        }
        isHandlingScan = true
        scope.launch {
            val userRes = vm.repo.getUserProfile(targetUid)
            val user = userRes.getOrNull()
            if (user == null) {
                statusMessage = "User not found on AGO"
                isHandlingScan = false
                return@launch
            }
            vm.socialRepo.openOrCreateDirectChat(user.userId).onSuccess { chatId ->
                isHandlingScan = false
                onScannedOpenChat(chatId)
            }.onFailure {
                statusMessage = it.localizedMessage ?: "Failed to open chat"
                isHandlingScan = false
            }
        }
    }

    val galleryQrPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let {
            val bmp = runCatching {
                context.contentResolver.openInputStream(it)?.use { stream -> BitmapFactory.decodeStream(stream) }
            }.getOrNull()
            if (bmp != null) {
                val decoded = MediaUtils.decodeQrFromBitmap(bmp)
                if (decoded != null) handleQrPayload(decoded)
                else statusMessage = "No QR code found in that image"
            }
        }
    }

    var hasCamPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val camPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamPerm = granted
        if (granted) scanModeCamera = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(strings.qrCode, style = MaterialTheme.typography.titleLarge)
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { tabIndex = 0; scanModeCamera = false },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (tabIndex == 0) AgoYellow else AgoLatte,
                    contentColor = AgoEspresso
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).testTag("qr_tab_my")
            ) { Text(strings.myQr, fontWeight = FontWeight.Bold) }

            Button(
                onClick = { tabIndex = 1 },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (tabIndex == 1) AgoYellow else AgoLatte,
                    contentColor = AgoEspresso
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).testTag("qr_tab_scan")
            ) { Text(strings.scanQr, fontWeight = FontWeight.Bold) }
        }

        Spacer(Modifier.height(16.dp))

        if (tabIndex == 0) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    color = AgoWhite,
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 6.dp,
                    modifier = Modifier.padding(8.dp)
                ) {
                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AgoAvatar(
                            photoBase64 = myProfile.photoBase64,
                            contentDescription = myProfile.fullName,
                            size = 64.dp,
                            ringColor = AgoCaramel,
                            onLongPressOpenLightbox = {}
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(myProfile.fullName, style = MaterialTheme.typography.titleMedium, color = AgoEspresso)
                        Text("@${myProfile.username}", style = MaterialTheme.typography.bodyMedium, color = AgoCaramel)
                        Spacer(Modifier.height(16.dp))
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "My AGO QR Code",
                            modifier = Modifier.size(220.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("ID: ${myProfile.userId.take(12)}...", style = MaterialTheme.typography.labelSmall, color = AgoCaramel)
                    }
                }

                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            SoundEffects.playShare()
                            val f = File(context.cacheDir, "ago_qr_${myProfile.username}.png")
                            FileOutputStream(f).use { qrBitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_TEXT, "Add me on AGO: @${myProfile.username}")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, strings.share))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.share)
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val ok = MediaUtils.saveBitmapToGallery(context, qrBitmap, "AGO_QR_${myProfile.username}")
                                statusMessage = if (ok) strings.savedToGallery else "Failed to save"
                            }
                        },
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, tint = AgoCaramel)
                        Spacer(Modifier.width(6.dp))
                        Text("Download")
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (hasCamPerm) scanModeCamera = true
                            else camPermLauncher.launch(Manifest.permission.CAMERA)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1f).testTag("qr_scan_camera_button")
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.scanWithCamera)
                    }

                    OutlinedButton(
                        onClick = {
                            galleryQrPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1f).testTag("qr_scan_gallery_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = AgoCaramel, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.scanFromGallery)
                    }
                }

                Spacer(Modifier.height(16.dp))

                if (scanModeCamera && hasCamPerm) {
                    val executor = remember { Executors.newSingleThreadExecutor() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    runCatching {
                                        val provider = cameraProviderFuture.get()
                                        val preview = Preview.Builder().build().also {
                                            it.surfaceProvider = previewView.surfaceProvider
                                        }
                                        val analyzer = ImageAnalysis.Builder()
                                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                            .build()
                                            .also { analysis ->
                                                analysis.setAnalyzer(executor) { imageProxy ->
                                                    try {
                                                        val yBuffer = imageProxy.planes[0].buffer
                                                        val uBuffer = imageProxy.planes[1].buffer
                                                        val vBuffer = imageProxy.planes[2].buffer
                                                        val ySize = yBuffer.remaining()
                                                        val uSize = uBuffer.remaining()
                                                        val vSize = vBuffer.remaining()
                                                        val nv21 = ByteArray(ySize + uSize + vSize)
                                                        yBuffer.get(nv21, 0, ySize)
                                                        vBuffer.get(nv21, ySize, vSize)
                                                        uBuffer.get(nv21, ySize + vSize, uSize)
                                                        val yuv = YuvImage(nv21, ImageFormat.NV21, imageProxy.width, imageProxy.height, null)
                                                        val out = ByteArrayOutputStream()
                                                        yuv.compressToJpeg(Rect(0, 0, imageProxy.width, imageProxy.height), 75, out)
                                                        val jpeg = out.toByteArray()
                                                        val bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
                                                        val decoded = bmp?.let { MediaUtils.decodeQrFromBitmap(it) }
                                                        if (decoded != null) {
                                                            ContextCompat.getMainExecutor(ctx).execute {
                                                                handleQrPayload(decoded)
                                                            }
                                                        }
                                                    } catch (_: Exception) {
                                                    } finally {
                                                        imageProxy.close()
                                                    }
                                                }
                                            }
                                        provider.unbindAll()
                                        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analyzer)
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Surface(
                        color = AgoLatte.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = AgoCaramel, modifier = Modifier.size(72.dp))
                            Spacer(Modifier.height(12.dp))
                            Text("Scan a friend's AGO QR using Camera or Gallery to open an instant chat.", color = AgoEspresso)
                        }
                    }
                }
            }
        }

        if (statusMessage != null) {
            Surface(color = AgoCaramel, shape = RoundedCornerShape(16.dp), modifier = Modifier.align(Alignment.CenterHorizontally).padding(12.dp)) {
                Text(statusMessage ?: "", color = AgoWhite, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
    }
}
