package com.example

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firestore.AgoRepository
import com.example.data.firestore.AgoSocialRepository
import com.example.data.firestore.UiState
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.localization.SupportedLanguages
import com.example.localization.stringsForLanguage
import com.example.ui.components.*
import com.example.ui.screens.*
import com.example.ui.theme.AgoCaramel
import com.example.ui.theme.AgoEspresso
import com.example.ui.theme.AgoTheme
import com.example.ui.theme.AgoYellow
import com.example.ui.viewmodel.AgoViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.agoPrefsDataStore by preferencesDataStore(name = "ago_prefs")
private val PREF_LANGUAGE_CODE = stringPreferencesKey("language_code")

sealed interface AgoRoute {
    data class Tab(val tab: AgoTab) : AgoRoute
    data class UserProfileRoute(val userId: String) : AgoRoute
    data class StoryStudio(val initialUri: Uri? = null) : AgoRoute
    data class StoryViewer(val authorId: String) : AgoRoute
    data class ChatDetail(val chatId: String) : AgoRoute
    data object QrCode : AgoRoute
    data class ActiveCall(val callId: String) : AgoRoute
    data object CallHistory : AgoRoute
    data class LiveStreamRoute(val liveId: String?, val title: String) : AgoRoute
    data object Settings : AgoRoute
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AgoRootApp()
        }
    }
}

@Composable
fun AgoRootApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isGuestMode by remember { mutableStateOf(false) }
    var pendingSignup by remember { mutableStateOf<PendingSignupData?>(null) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser != null) {
                isGuestMode = false
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val storedLangCode by remember(context) {
        context.agoPrefsDataStore.data.map { prefs -> prefs[PREF_LANGUAGE_CODE] ?: "en" }
    }.collectAsState(initial = "en")

    var showAuthLanguagePicker by remember { mutableStateOf(false) }

    val user = currentUser
    if (user == null) {
        val langMeta = SupportedLanguages.firstOrNull { it.code == storedLangCode }
        val isRtl = langMeta?.isRtl ?: false
        val strings = remember(storedLangCode) { stringsForLanguage(storedLangCode) }

        CompositionLocalProvider(
            LocalAgoStrings provides strings,
            LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            if (!isGuestMode) {
                AgoTheme(darkTheme = false, isRtlLanguage = isRtl) {
                    AuthScreen(
                        onOpenLanguagePicker = { showAuthLanguagePicker = true },
                        onCreateAccountDataReady = { pendingSignup = it },
                        onContinueAsGuest = { isGuestMode = true },
                        onAuthSuccess = { isGuestMode = false }
                    )
                    if (showAuthLanguagePicker) {
                        LanguagePickerDialog(
                            currentCode = storedLangCode,
                            onSelect = { code ->
                                scope.launch {
                                    context.agoPrefsDataStore.edit { it[PREF_LANGUAGE_CODE] = code }
                                }
                            },
                            onDismiss = { showAuthLanguagePicker = false }
                        )
                    }
                }
            } else {
                GuestAgoApp(
                    activeLangCode = storedLangCode,
                    onLanguageSelected = { code ->
                        scope.launch {
                            context.agoPrefsDataStore.edit { it[PREF_LANGUAGE_CODE] = code }
                        }
                    },
                    onExitGuestToAuth = { isGuestMode = false }
                )
            }
        }
    } else {
        key(user.uid) {
            AuthenticatedUserSession(
                authUser = user,
                fallbackLanguageCode = storedLangCode,
                pendingSignup = pendingSignup,
                onClearPendingSignup = { pendingSignup = null },
                onSaveLocalLanguage = { code ->
                    scope.launch {
                        context.agoPrefsDataStore.edit { it[PREF_LANGUAGE_CODE] = code }
                    }
                }
            )
        }
    }
}

@Composable
private fun AuthenticatedUserSession(
    authUser: FirebaseUser,
    fallbackLanguageCode: String,
    pendingSignup: PendingSignupData?,
    onClearPendingSignup: () -> Unit,
    onSaveLocalLanguage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: AgoViewModel = viewModel(
        key = authUser.uid,
        factory = viewModelFactory {
            initializer {
                val appCtx = context.applicationContext
                val db = FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
                AgoViewModel(
                    repo = AgoRepository(db),
                    socialRepo = AgoSocialRepository(db),
                    currentUserId = authUser.uid
                )
            }
        }
    )

    val myProfileState by vm.myProfile.collectAsState()
    val privateAcct by vm.privateAccount.collectAsState()

    val activeLangCode = privateAcct?.languageCode?.ifBlank { fallbackLanguageCode } ?: fallbackLanguageCode
    val darkMode = privateAcct?.darkMode ?: false
    val langMeta = SupportedLanguages.firstOrNull { it.code == activeLangCode }
    val isRtl = langMeta?.isRtl ?: false
    val strings = remember(activeLangCode) { stringsForLanguage(activeLangCode) }

    CompositionLocalProvider(
        LocalAgoStrings provides strings,
        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        AgoTheme(darkTheme = darkMode, isRtlLanguage = isRtl) {
            when (val state = myProfileState) {
                is UiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = AgoCaramel)
                    }
                }
                is UiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = { signOutUser(credentialManager, scope) },
                                colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Text(strings.logout)
                            }
                        }
                    }
                }
                is UiState.Success -> {
                    val profile = state.data
                    if (profile == null) {
                        ProfileSetupScreen(
                            repo = vm.repo,
                            uid = authUser.uid,
                            initialEmail = authUser.email ?: "",
                            initialDisplayName = authUser.displayName ?: "",
                            pendingSignup = pendingSignup,
                            onCompleted = onClearPendingSignup
                        )
                    } else {
                        AuthenticatedAgoApp(
                            vm = vm,
                            myProfile = profile,
                            activeLangCode = activeLangCode,
                            darkMode = darkMode,
                            onLanguageSelected = { code ->
                                onSaveLocalLanguage(code)
                                scope.launch {
                                    vm.repo.updatePrivateSettings(languageCode = code)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuestAgoApp(
    activeLangCode: String,
    onLanguageSelected: (String) -> Unit,
    onExitGuestToAuth: () -> Unit
) {
    val strings = LocalAgoStrings.current
    val langMeta = SupportedLanguages.firstOrNull { it.code == activeLangCode }
    val isRtl = langMeta?.isRtl ?: false

    var currentTab by remember { mutableStateOf(AgoTab.HOME) }
    var guestDarkMode by remember { mutableStateOf(false) }
    var guestSounds by remember { mutableStateOf(com.example.util.SoundEffects.enabled) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showBluetoothDialog by remember { mutableStateOf(false) }
    var showGuestSettings by remember { mutableStateOf(false) }

    BackHandler {
        if (showGuestSettings) {
            showGuestSettings = false
        } else if (currentTab != AgoTab.HOME) {
            currentTab = AgoTab.HOME
        } else {
            onExitGuestToAuth()
        }
    }

    AgoTheme(darkTheme = guestDarkMode, isRtlLanguage = isRtl) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (showGuestSettings) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showGuestSettings = false }) {
                                Text("←", style = MaterialTheme.typography.titleLarge)
                            }
                            Text("${strings.settings} (${strings.guestBadge})", style = MaterialTheme.typography.titleLarge)
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(strings.sounds, style = MaterialTheme.typography.titleMedium)
                                    Switch(
                                        checked = guestSounds,
                                        onCheckedChange = {
                                            guestSounds = it
                                            com.example.util.SoundEffects.enabled = it
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = com.example.ui.theme.AgoWhite,
                                            checkedTrackColor = AgoCaramel
                                        )
                                    )
                                }
                                HorizontalDivider(color = com.example.ui.theme.AgoLatte)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(strings.darkMode, style = MaterialTheme.typography.titleMedium)
                                    Switch(
                                        checked = guestDarkMode,
                                        onCheckedChange = { guestDarkMode = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = com.example.ui.theme.AgoWhite,
                                            checkedTrackColor = AgoCaramel
                                        )
                                    )
                                }
                                HorizontalDivider(color = com.example.ui.theme.AgoLatte)
                                OutlinedButton(
                                    onClick = { showLanguagePicker = true },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("${strings.language}: ${langMeta?.nativeName ?: "English"}")
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = onExitGuestToAuth,
                            colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) {
                            Text(strings.signInOrCreateAccount, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        AgoTopHeader(
                            onOpenLanguagePicker = { showLanguagePicker = true },
                            onOpenBluetoothShare = { showBluetoothDialog = true },
                            onOpenCallsHistory = { onExitGuestToAuth() },
                            onOpenSettings = { showGuestSettings = true }
                        )
                    },
                    bottomBar = {
                        AgoBottomBar(
                            currentTab = currentTab,
                            unreadMessagesCount = 0,
                            onSelectTab = { currentTab = it }
                        )
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(24.dp),
                            shadowElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    color = AgoCaramel,
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(
                                        text = strings.guestBadge,
                                        color = com.example.ui.theme.AgoWhite,
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = when (currentTab) {
                                        AgoTab.HOME -> strings.home
                                        AgoTab.SEARCH -> strings.search
                                        AgoTab.CAMERA -> strings.createPost
                                        AgoTab.MESSAGES -> strings.messages
                                        AgoTab.PROFILE -> strings.profile
                                    },
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = strings.guestFeedBanner,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(20.dp))
                                Button(
                                    onClick = onExitGuestToAuth,
                                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.fillMaxWidth().height(52.dp)
                                ) {
                                    Text(strings.signInOrCreateAccount, style = MaterialTheme.typography.labelLarge)
                                }
                                Spacer(Modifier.height(8.dp))
                                TextButton(onClick = onExitGuestToAuth) {
                                    Text(strings.exitGuestMode, color = AgoCaramel)
                                }
                            }
                        }
                    }
                }
            }

            if (showBluetoothDialog) {
                BluetoothShareDialog(onDismiss = { showBluetoothDialog = false })
            }

            if (showLanguagePicker) {
                LanguagePickerDialog(
                    currentCode = activeLangCode,
                    onSelect = onLanguageSelected,
                    onDismiss = { showLanguagePicker = false }
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedAgoApp(
    vm: AgoViewModel,
    myProfile: UserProfile,
    activeLangCode: String,
    darkMode: Boolean,
    onLanguageSelected: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val backStack = remember { mutableStateListOf<AgoRoute>(AgoRoute.Tab(AgoTab.HOME)) }
    val currentRoute = backStack.lastOrNull() ?: AgoRoute.Tab(AgoTab.HOME)

    val chats by vm.chats.collectAsState()
    val calls by vm.calls.collectAsState()

    var showLanguagePicker by remember { mutableStateOf(false) }
    var showBluetoothDialog by remember { mutableStateOf(false) }
    var lightboxPhotoB64 by remember { mutableStateOf<String?>(null) }

    val unreadCount = remember(chats, myProfile.userId) {
        chats.sumOf { (it.unreadCounts[myProfile.userId] ?: 0L).toInt() }
    }

    val incomingRingingCall = remember(calls, myProfile.userId, currentRoute) {
        if (currentRoute is AgoRoute.ActiveCall) null
        else calls.firstOrNull {
            it.status == "RINGING" &&
                it.callerId != myProfile.userId &&
                myProfile.userId in it.participantUids
        }
    }

    fun pushRoute(route: AgoRoute) {
        backStack.add(route)
    }

    fun popRoute() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        } else {
            backStack[0] = AgoRoute.Tab(AgoTab.HOME)
        }
    }

    fun replaceTop(route: AgoRoute) {
        if (backStack.size > 1) {
            backStack[backStack.lastIndex] = route
        } else {
            backStack.add(route)
        }
    }

    fun selectTab(tab: AgoTab) {
        backStack.clear()
        backStack.add(AgoRoute.Tab(tab))
    }

    fun openChatWithUser(targetUid: String) {
        scope.launch {
            vm.socialRepo.openOrCreateDirectChat(targetUid).onSuccess { chatId ->
                pushRoute(AgoRoute.ChatDetail(chatId))
            }
        }
    }

    fun initiateCall(participantUids: List<String>, chatId: String, videoCall: Boolean) {
        scope.launch {
            vm.socialRepo.startCall(
                caller = myProfile,
                participantUids = participantUids,
                chatId = chatId,
                videoCall = videoCall,
                offerSdp = ""
            ).onSuccess { callId ->
                pushRoute(AgoRoute.ActiveCall(callId))
            }
        }
    }

    if (currentRoute is AgoRoute.Tab && currentRoute.tab != AgoTab.HOME) {
        BackHandler {
            selectTab(AgoTab.HOME)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (currentRoute) {
            is AgoRoute.Tab -> {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        AgoTopHeader(
                            onOpenLanguagePicker = { showLanguagePicker = true },
                            onOpenBluetoothShare = { showBluetoothDialog = true },
                            onOpenCallsHistory = { pushRoute(AgoRoute.CallHistory) },
                            onOpenSettings = { pushRoute(AgoRoute.Settings) }
                        )
                    },
                    bottomBar = {
                        AgoBottomBar(
                            currentTab = currentRoute.tab,
                            unreadMessagesCount = unreadCount,
                            onSelectTab = { selectTab(it) }
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (currentRoute.tab) {
                            AgoTab.HOME -> HomeFeedScreen(
                                vm = vm,
                                myProfile = myProfile,
                                onOpenUserProfile = { pushRoute(AgoRoute.UserProfileRoute(it)) },
                                onOpenStoryStudio = { pushRoute(AgoRoute.StoryStudio(null)) },
                                onOpenStoryViewer = { pushRoute(AgoRoute.StoryViewer(it)) },
                                onOpenLiveViewer = { live -> pushRoute(AgoRoute.LiveStreamRoute(live.id, live.title)) },
                                onOpenBluetoothShare = { showBluetoothDialog = true },
                                onOpenChat = { pushRoute(AgoRoute.ChatDetail(it)) },
                                onOpenLightbox = { lightboxPhotoB64 = it }
                            )
                            AgoTab.SEARCH -> SearchScreen(
                                vm = vm,
                                myProfileId = myProfile.userId,
                                onOpenUserProfile = { pushRoute(AgoRoute.UserProfileRoute(it)) },
                                onOpenLightbox = { lightboxPhotoB64 = it }
                            )
                            AgoTab.CAMERA -> CameraAndUploadScreen(
                                vm = vm,
                                myProfile = myProfile,
                                onOpenStoryStudio = { uri -> pushRoute(AgoRoute.StoryStudio(uri)) },
                                onStartLiveStream = { title -> pushRoute(AgoRoute.LiveStreamRoute(null, title)) },
                                onPublished = { selectTab(AgoTab.HOME) }
                            )
                            AgoTab.MESSAGES -> MessagesListScreen(
                                vm = vm,
                                myProfile = myProfile,
                                onOpenChat = { pushRoute(AgoRoute.ChatDetail(it)) },
                                onOpenQr = { pushRoute(AgoRoute.QrCode) },
                                onOpenCallHistory = { pushRoute(AgoRoute.CallHistory) },
                                onOpenLightbox = { lightboxPhotoB64 = it }
                            )
                            AgoTab.PROFILE -> ProfileScreen(
                                vm = vm,
                                targetUserId = myProfile.userId,
                                myProfile = myProfile,
                                onOpenChatWithUser = { openChatWithUser(it) },
                                onStartCallWithUser = { peer, video ->
                                    initiateCall(listOf(peer.userId), "", video)
                                },
                                onOpenStoryViewer = { pushRoute(AgoRoute.StoryViewer(it)) },
                                onOpenQrCode = { pushRoute(AgoRoute.QrCode) },
                                onOpenSettings = { pushRoute(AgoRoute.Settings) },
                                onBack = null,
                                onOpenLightbox = { lightboxPhotoB64 = it }
                            )
                        }
                    }
                }
            }
            is AgoRoute.UserProfileRoute -> {
                ProfileScreen(
                    vm = vm,
                    targetUserId = currentRoute.userId,
                    myProfile = myProfile,
                    onOpenChatWithUser = { openChatWithUser(it) },
                    onStartCallWithUser = { peer, video ->
                        initiateCall(listOf(peer.userId), "", video)
                    },
                    onOpenStoryViewer = { pushRoute(AgoRoute.StoryViewer(it)) },
                    onOpenQrCode = { pushRoute(AgoRoute.QrCode) },
                    onOpenSettings = { pushRoute(AgoRoute.Settings) },
                    onBack = { popRoute() },
                    onOpenLightbox = { lightboxPhotoB64 = it }
                )
            }
            is AgoRoute.StoryStudio -> {
                StoryStudioScreen(
                    vm = vm,
                    myProfile = myProfile,
                    initialUri = currentRoute.initialUri,
                    onBack = { popRoute() },
                    onPublished = { selectTab(AgoTab.HOME) }
                )
            }
            is AgoRoute.StoryViewer -> {
                StoryViewerScreen(
                    vm = vm,
                    authorId = currentRoute.authorId,
                    myProfile = myProfile,
                    onBack = { popRoute() },
                    onOpenChat = { chatId -> replaceTop(AgoRoute.ChatDetail(chatId)) },
                    onOpenLightbox = { lightboxPhotoB64 = it }
                )
            }
            is AgoRoute.ChatDetail -> {
                ChatDetailScreen(
                    vm = vm,
                    chatId = currentRoute.chatId,
                    myProfile = myProfile,
                    onBack = { popRoute() },
                    onStartCall = { chat, video ->
                        initiateCall(chat.memberUids, chat.id, video)
                    },
                    onOpenLightbox = { lightboxPhotoB64 = it }
                )
            }
            is AgoRoute.QrCode -> {
                QrCodeScreen(
                    vm = vm,
                    myProfile = myProfile,
                    onBack = { popRoute() },
                    onScannedOpenChat = { chatId -> replaceTop(AgoRoute.ChatDetail(chatId)) }
                )
            }
            is AgoRoute.ActiveCall -> {
                ActiveCallScreen(
                    vm = vm,
                    callId = currentRoute.callId,
                    myProfile = myProfile,
                    onCallEnded = { popRoute() }
                )
            }
            is AgoRoute.CallHistory -> {
                CallHistoryScreen(
                    vm = vm,
                    myProfile = myProfile,
                    onBack = { popRoute() },
                    onRedial = { peer, video ->
                        initiateCall(listOf(peer.userId), "", video)
                    },
                    onOpenLightbox = { lightboxPhotoB64 = it }
                )
            }
            is AgoRoute.LiveStreamRoute -> {
                LiveStreamScreen(
                    vm = vm,
                    myProfile = myProfile,
                    initialLiveId = currentRoute.liveId,
                    initialTitle = currentRoute.title,
                    onBack = { popRoute() },
                    onOpenLightbox = { lightboxPhotoB64 = it }
                )
            }
            is AgoRoute.Settings -> {
                SettingsScreen(
                    vm = vm,
                    myProfile = myProfile,
                    currentLanguageCode = activeLangCode,
                    currentDarkMode = darkMode,
                    onBack = { popRoute() },
                    onOpenLanguagePicker = { showLanguagePicker = true },
                    onOpenQrCode = { pushRoute(AgoRoute.QrCode) },
                    onOpenCallHistory = { pushRoute(AgoRoute.CallHistory) },
                    onOpenLightbox = { lightboxPhotoB64 = it }
                )
            }
        }

        // Global Overlays: Incoming Call, Lightbox, Bluetooth Share, Language Picker
        incomingRingingCall?.let { incoming ->
            IncomingCallBanner(
                call = incoming,
                onAccept = {
                    scope.launch {
                        vm.socialRepo.updateCallSignaling(incoming.id, "ACTIVE")
                        pushRoute(AgoRoute.ActiveCall(incoming.id))
                    }
                },
                onDecline = {
                    scope.launch {
                        vm.socialRepo.updateCallSignaling(incoming.id, "DECLINED")
                    }
                }
            )
        }

        lightboxPhotoB64?.let { photo ->
            FullscreenPhotoLightbox(
                photoBase64 = photo,
                onDismiss = { lightboxPhotoB64 = null }
            )
        }

        if (showBluetoothDialog) {
            BluetoothShareDialog(
                onDismiss = { showBluetoothDialog = false }
            )
        }

        if (showLanguagePicker) {
            LanguagePickerDialog(
                currentCode = activeLangCode,
                onSelect = onLanguageSelected,
                onDismiss = { showLanguagePicker = false }
            )
        }
    }
}
