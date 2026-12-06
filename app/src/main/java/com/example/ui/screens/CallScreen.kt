package com.example.ui.screens

import android.media.RingtoneManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.CallSession
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoAvatar
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.webrtc.WebRtcManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun ActiveCallScreen(
    vm: AgoViewModel,
    callId: String,
    myProfile: UserProfile,
    onCallEnded: () -> Unit
) {
    BackHandler { onCallEnded() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val calls by vm.calls.collectAsState()
    val allUsers by vm.allUsers.collectAsState()
    val call = calls.firstOrNull { it.id == callId }

    var micMuted by remember { mutableStateOf(false) }
    var speakerOn by remember { mutableStateOf(true) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var localRenderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var remoteRenderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var answeredRemote by remember { mutableStateOf(false) }
    var handledOffer by remember { mutableStateOf(false) }

    val webRtc = remember { WebRtcManager(context) }

    val remoteCandidates by vm.socialRepo.observeCallIceCandidates(callId, myProfile.userId)
        .collectAsState(initial = emptyList())

    LaunchedEffect(call?.status) {
        if (call != null && (call.status == "ENDED" || call.status == "DECLINED" || call.status == "MISSED")) {
            onCallEnded()
        }
    }

    LaunchedEffect(call?.status) {
        if (call?.status == "ACTIVE") {
            while (true) {
                delay(1000)
                elapsedSec++
            }
        }
    }

    LaunchedEffect(call?.id, localRenderer, remoteRenderer) {
        if (call == null) return@LaunchedEffect
        if (call.videoCall && (localRenderer == null || remoteRenderer == null)) return@LaunchedEffect
        if (call.callerId == myProfile.userId && !handledOffer) {
            handledOffer = true
            webRtc.initialize(
                isVideo = call.videoCall,
                localView = localRenderer,
                remoteView = remoteRenderer,
                onIceCandidate = { cand ->
                    scope.launch {
                        vm.socialRepo.sendCallIceCandidate(
                            callId = call.id,
                            participantUids = call.participantUids,
                            sdpMid = cand.sdpMid ?: "",
                            sdpMLineIndex = cand.sdpMLineIndex,
                            candidate = cand.sdp
                        )
                    }
                }
            )
            if (call.offerSdp.isBlank()) {
                webRtc.createOffer { offerSdp ->
                    scope.launch {
                        vm.socialRepo.updateCallSignaling(call.id, call.status, offerSdp = offerSdp)
                    }
                }
            }
            webRtc.setSpeakerphoneOn(call.videoCall)
        } else if (call.callerId != myProfile.userId && call.offerSdp.isNotBlank() && !handledOffer) {
            handledOffer = true
            webRtc.initialize(
                isVideo = call.videoCall,
                localView = localRenderer,
                remoteView = remoteRenderer,
                onIceCandidate = { cand ->
                    scope.launch {
                        vm.socialRepo.sendCallIceCandidate(
                            callId = call.id,
                            participantUids = call.participantUids,
                            sdpMid = cand.sdpMid ?: "",
                            sdpMLineIndex = cand.sdpMLineIndex,
                            candidate = cand.sdp
                        )
                    }
                }
            )
            webRtc.acceptOfferAndCreateAnswer(call.offerSdp) { answerSdp ->
                scope.launch {
                    vm.socialRepo.updateCallSignaling(call.id, "ACTIVE", answerSdp)
                }
            }
            webRtc.setSpeakerphoneOn(call.videoCall)
        }
    }

    LaunchedEffect(call?.answerSdp) {
        if (call != null && call.callerId == myProfile.userId && call.answerSdp.isNotBlank() && !answeredRemote) {
            answeredRemote = true
            webRtc.setRemoteAnswer(call.answerSdp)
        }
    }

    LaunchedEffect(remoteCandidates) {
        remoteCandidates.filter { it.senderId != myProfile.userId }.forEach { c ->
            webRtc.addIceCandidate(c.sdpMid, c.sdpMLineIndex.toInt(), c.candidate)
        }
    }

    DisposableEffect(Unit) {
        onDispose { webRtc.release() }
    }

    val peerId = call?.participantUids?.firstOrNull { it != myProfile.userId }
    val peer = allUsers.firstOrNull { it.userId == peerId }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AgoEspresso)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (call?.videoCall == true) {
            AndroidView(
                factory = { ctx ->
                    SurfaceViewRenderer(ctx).apply {
                        init(webRtc.eglContext, null)
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        remoteRenderer = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            AndroidView(
                factory = { ctx ->
                    SurfaceViewRenderer(ctx).apply {
                        init(webRtc.eglContext, null)
                        setMirror(true)
                        setZOrderMediaOverlay(true)
                        localRenderer = this
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(width = 110.dp, height = 155.dp)
                    .clip(RoundedCornerShape(18.dp))
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AgoAvatar(
                    photoBase64 = peer?.photoBase64 ?: call?.callerPhotoBase64 ?: "",
                    contentDescription = peer?.fullName ?: "Call",
                    size = 120.dp,
                    ringColor = AgoYellow,
                    onLongPressOpenLightbox = {}
                )
                Spacer(Modifier.height(16.dp))
                Text(peer?.fullName ?: call?.callerName ?: "AGO Call", color = AgoWhite, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (call?.status == "ACTIVE") "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60) else (call?.status ?: "Calling..."),
                    color = AgoYellow,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        // Bottom Call Controls
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 32.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    micMuted = !micMuted
                    webRtc.setMicMuted(micMuted)
                },
                modifier = Modifier.size(56.dp).clip(CircleShape).background(if (micMuted) AgoYellow else AgoDarkCard)
            ) {
                Icon(if (micMuted) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Mute", tint = if (micMuted) AgoEspresso else AgoWhite)
            }

            if (call?.videoCall == true) {
                IconButton(
                    onClick = { webRtc.switchCamera() },
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(AgoDarkCard)
                ) {
                    Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera", tint = AgoWhite)
                }
            }

            IconButton(
                onClick = {
                    speakerOn = !speakerOn
                    webRtc.setSpeakerphoneOn(speakerOn)
                },
                modifier = Modifier.size(56.dp).clip(CircleShape).background(if (speakerOn) AgoCaramel else AgoDarkCard)
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Speaker", tint = AgoWhite)
            }

            IconButton(
                onClick = {
                    scope.launch {
                        vm.socialRepo.updateCallSignaling(callId, "ENDED")
                        onCallEnded()
                    }
                },
                modifier = Modifier.size(64.dp).clip(CircleShape).background(AgoYellow)
            ) {
                Icon(Icons.Default.CallEnd, contentDescription = "End Call", tint = AgoEspresso, modifier = Modifier.size(30.dp))
            }
        }
    }
}

@Composable
fun IncomingCallBanner(
    call: CallSession,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAgoStrings.current

    DisposableEffect(call.id) {
        val ringtone = runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            RingtoneManager.getRingtone(context, uri)?.apply { play() }
        }.getOrNull()
        onDispose {
            runCatching { ringtone?.stop() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AgoEspresso.copy(alpha = 0.94f))
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text(
                text = if (call.videoCall) "Incoming Video Call" else "Incoming Voice Call",
                color = AgoYellow,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(20.dp))
            AgoAvatar(
                photoBase64 = call.callerPhotoBase64,
                contentDescription = call.callerName,
                size = 112.dp,
                ringColor = AgoYellow,
                onLongPressOpenLightbox = {}
            )
            Spacer(Modifier.height(14.dp))
            Text(call.callerName, color = AgoWhite, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(40.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Button(
                    onClick = onDecline,
                    colors = ButtonDefaults.buttonColors(containerColor = AgoLatte, contentColor = AgoEspresso),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.height(56.dp)
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.decline, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onAccept,
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.height(56.dp)
                ) {
                    Icon(Icons.Default.Call, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.accept, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun CallHistoryScreen(
    vm: AgoViewModel,
    myProfile: UserProfile,
    onBack: () -> Unit,
    onRedial: (UserProfile, Boolean) -> Unit,
    onOpenLightbox: (String) -> Unit
) {
    BackHandler { onBack() }

    val strings = LocalAgoStrings.current
    val calls by vm.calls.collectAsState()
    val allUsers by vm.allUsers.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(strings.callHistory, style = MaterialTheme.typography.titleLarge)
        }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (calls.isEmpty()) {
                item {
                    Surface(color = AgoLatte, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("No calls yet", color = AgoEspresso, modifier = Modifier.padding(20.dp))
                    }
                }
            }
            items(calls, key = { it.id }) { call ->
                val peerId = call.participantUids.firstOrNull { it != myProfile.userId }
                val peer = allUsers.firstOrNull { it.userId == peerId }
                val date = call.createdAt?.toDate()?.let {
                    SimpleDateFormat("MMM d • HH:mm", Locale.getDefault()).format(it)
                } ?: ""
                Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), shape = RoundedCornerShape(18.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AgoAvatar(
                            photoBase64 = peer?.photoBase64 ?: call.callerPhotoBase64,
                            contentDescription = peer?.fullName ?: call.callerName,
                            size = 46.dp,
                            onLongPressOpenLightbox = onOpenLightbox
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer?.fullName ?: call.callerName, style = MaterialTheme.typography.titleMedium)
                            Text("${if (call.videoCall) "Video" else "Voice"} • ${call.status} • $date", style = MaterialTheme.typography.labelSmall, color = AgoCaramel)
                        }
                        if (peer != null) {
                            IconButton(onClick = { onRedial(peer, call.videoCall) }) {
                                Icon(if (call.videoCall) Icons.Default.Videocam else Icons.Default.Call, contentDescription = "Redial", tint = AgoCaramel)
                            }
                        }
                    }
                }
            }
        }
    }
}
