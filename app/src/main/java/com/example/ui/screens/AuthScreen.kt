package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.data.firestore.AgoRepository
import com.example.localization.LocalAgoStrings
import com.example.ui.theme.*
import com.example.util.MediaUtils
import com.example.util.SoundEffects
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(context, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(context as Activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Sign in failed")
        }
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

data class PendingSignupData(
    val fullName: String = "",
    val username: String = "",
    val bio: String = "",
    val photoBase64: String = ""
)

@Composable
fun AuthScreen(
    onOpenLanguagePicker: () -> Unit,
    onCreateAccountDataReady: (PendingSignupData) -> Unit = {},
    onContinueAsGuest: () -> Unit = {},
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isCreateAccountTab by remember { mutableStateOf(false) }

    // Create Account fields
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var photoBase64 by remember { mutableStateOf("") }
    var usernameError by remember { mutableStateOf<String?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val encoded = MediaUtils.compressUriToBase64(context, it, maxDim = 360)
                if (encoded != null) photoBase64 = encoded
            }
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            photoBase64 = MediaUtils.encodeBitmapToBase64(bitmap, maxDim = 360)
        }
    }

    val previewBitmap = remember(photoBase64) { MediaUtils.decodeBase64Bitmap(photoBase64) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(
                    onClick = {
                        SoundEffects.playClick()
                        onOpenLanguagePicker()
                    },
                    modifier = Modifier.testTag("auth_language_button")
                ) {
                    Icon(Icons.Filled.Language, contentDescription = strings.language, tint = AgoCaramel)
                }
            }

            Spacer(Modifier.height(12.dp))

            // Big AGO logo
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = AgoCaramel, spotColor = AgoCaramel)
                    .clip(RoundedCornerShape(28.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ago_logo),
                    contentDescription = "AGO Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "AGO",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(AgoSoftPink)
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = strings.tagline,
                style = MaterialTheme.typography.bodyLarge,
                color = AgoCaramel,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(22.dp))

            // Auth Card with Sign In / Create Account Tabs
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Segmented Tab Toggle: Sign In | Create Account
                    Surface(
                        color = AgoWhite.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (!isCreateAccountTab) AgoCaramel else AgoWhite.copy(alpha = 0f))
                                    .clickable {
                                        SoundEffects.playClick()
                                        errorMessage = null
                                        isCreateAccountTab = false
                                    }
                                    .padding(vertical = 10.dp)
                                    .testTag("auth_tab_sign_in"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.signInTab,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (!isCreateAccountTab) AgoWhite else AgoEspresso,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isCreateAccountTab) AgoCaramel else AgoWhite.copy(alpha = 0f))
                                    .clickable {
                                        SoundEffects.playClick()
                                        errorMessage = null
                                        isCreateAccountTab = true
                                    }
                                    .padding(vertical = 10.dp)
                                    .testTag("auth_tab_create_account"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.createAccountTab,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isCreateAccountTab) AgoWhite else AgoEspresso,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    if (!isCreateAccountTab) {
                        Text(
                            text = strings.completeProfile,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(16.dp))

                        Button(
                            onClick = {
                                SoundEffects.playClick()
                                errorMessage = null
                                isLoading = true
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = {
                                        isLoading = false
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isLoading = false
                                        errorMessage = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = { isLoading = false }
                                )
                            },
                            enabled = !isLoading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AgoYellow,
                                contentColor = AgoEspresso
                            ),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("google_sign_in_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = AgoEspresso,
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Icon(Icons.Filled.Login, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = strings.signInWithGoogle,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    } else {
                        // Create Account Form (Avatar, Full Name, Username, Bio -> Google Sign-In)
                        Box(
                            modifier = Modifier
                                .size(86.dp)
                                .border(2.5.dp, AgoCaramel, CircleShape)
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(AgoWhite),
                            contentAlignment = Alignment.Center
                        ) {
                            if (previewBitmap != null) {
                                Image(
                                    bitmap = previewBitmap.asImageBitmap(),
                                    contentDescription = "Profile photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Image(
                                    painter = painterResource(id = R.drawable.ago_logo),
                                    contentDescription = "Default AGO Avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    SoundEffects.playCameraShutter()
                                    cameraPreviewLauncher.launch(null)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("signup_camera_photo_button")
                            ) {
                                Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = AgoCaramel, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.camera, color = AgoEspresso)
                            }
                            OutlinedButton(
                                onClick = {
                                    SoundEffects.playClick()
                                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("signup_gallery_photo_button")
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = AgoCaramel, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.gallery, color = AgoEspresso)
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text(strings.fullName) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = AgoWhite,
                                unfocusedContainerColor = AgoWhite
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_fullname_input")
                        )

                        Spacer(Modifier.height(10.dp))

                        OutlinedTextField(
                            value = username,
                            onValueChange = { next ->
                                val cleaned = next.lowercase().replace(" ", "")
                                username = cleaned
                                usernameError = if (cleaned.isNotEmpty() && !cleaned.matches(Regex("^[a-z0-9_.]{3,30}$"))) {
                                    strings.usernameInvalid
                                } else null
                            },
                            label = { Text(strings.username) },
                            prefix = { Text("@", color = AgoCaramel) },
                            singleLine = true,
                            isError = usernameError != null,
                            supportingText = usernameError?.let { msg -> { Text(msg, color = AgoCaramel) } },
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = AgoWhite,
                                unfocusedContainerColor = AgoWhite
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_username_input")
                        )

                        Spacer(Modifier.height(10.dp))

                        OutlinedTextField(
                            value = bio,
                            onValueChange = { bio = it.take(240) },
                            label = { Text(strings.bio) },
                            maxLines = 2,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = AgoWhite,
                                unfocusedContainerColor = AgoWhite
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_bio_input")
                        )

                        Spacer(Modifier.height(16.dp))

                        Button(
                            onClick = {
                                SoundEffects.playClick()
                                errorMessage = null
                                val cleanUsername = username.trim().lowercase()
                                if (fullName.isBlank()) {
                                    errorMessage = "Please enter your full name."
                                    return@Button
                                }
                                if (!cleanUsername.matches(Regex("^[a-z0-9_.]{3,30}$"))) {
                                    usernameError = strings.usernameInvalid
                                    return@Button
                                }
                                onCreateAccountDataReady(
                                    PendingSignupData(
                                        fullName = fullName.trim(),
                                        username = cleanUsername,
                                        bio = bio.trim(),
                                        photoBase64 = photoBase64
                                    )
                                )
                                isLoading = true
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = {
                                        isLoading = false
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isLoading = false
                                        errorMessage = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = { isLoading = false }
                                )
                            },
                            enabled = !isLoading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AgoYellow,
                                contentColor = AgoEspresso
                            ),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("create_account_submit_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = AgoEspresso,
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Icon(Icons.Filled.PersonAdd, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = strings.createAccountWithGoogle,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }

                    if (errorMessage != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = errorMessage ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AgoEspresso,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Surface(
                        color = AgoWhite.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.QrCode2,
                                contentDescription = null,
                                tint = AgoCaramel,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = strings.emailPasswordConsoleNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = AgoEspresso
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Continue as Guest Button
            OutlinedButton(
                onClick = {
                    SoundEffects.playClick()
                    onContinueAsGuest()
                },
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, AgoCaramel),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("guest_enter_button")
            ) {
                Icon(Icons.Filled.PersonOutline, contentDescription = null, tint = AgoCaramel)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.continueAsGuest,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Composable
fun ProfileSetupScreen(
    repo: AgoRepository,
    uid: String,
    initialEmail: String,
    initialDisplayName: String,
    pendingSignup: PendingSignupData? = null,
    onCompleted: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()

    var fullName by remember {
        mutableStateOf(pendingSignup?.fullName?.ifBlank { initialDisplayName } ?: initialDisplayName.ifBlank { "" })
    }
    var username by remember {
        val seed = pendingSignup?.username?.ifBlank { null }
            ?: initialEmail.substringBefore("@").lowercase().replace(Regex("[^a-z0-9_.]"), "")
        mutableStateOf(if (seed.length >= 3) seed else "")
    }
    var bio by remember { mutableStateOf(pendingSignup?.bio ?: "") }
    var photoBase64 by remember { mutableStateOf(pendingSignup?.photoBase64 ?: "") }
    var isChecking by remember { mutableStateOf(false) }
    var usernameError by remember { mutableStateOf<String?>(null) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val encoded = MediaUtils.compressUriToBase64(context, it, maxDim = 360)
                if (encoded != null) photoBase64 = encoded
            }
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            photoBase64 = MediaUtils.encodeBitmapToBase64(bitmap, maxDim = 360)
        }
    }

    val previewBitmap = remember(photoBase64) { MediaUtils.decodeBase64Bitmap(photoBase64) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = strings.completeProfile,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(20.dp))

            Box(
                modifier = Modifier
                    .size(110.dp)
                    .border(3.dp, AgoCaramel, CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(AgoLatte),
                contentAlignment = Alignment.Center
            ) {
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Profile photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.ago_logo),
                        contentDescription = "Default AGO Avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = {
                        SoundEffects.playCameraShutter()
                        cameraPreviewLauncher.launch(null)
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("setup_camera_photo_button")
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = AgoCaramel)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.camera, color = MaterialTheme.colorScheme.onBackground)
                }
                OutlinedButton(
                    onClick = {
                        SoundEffects.playClick()
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("setup_gallery_photo_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = AgoCaramel)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.gallery, color = MaterialTheme.colorScheme.onBackground)
                }
            }

            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text(strings.fullName) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup_fullname_input")
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = username,
                onValueChange = { next ->
                    val cleaned = next.lowercase().replace(" ", "")
                    username = cleaned
                    usernameError = if (!cleaned.matches(Regex("^[a-z0-9_.]{3,30}$"))) {
                        strings.usernameInvalid
                    } else null
                },
                label = { Text(strings.username) },
                prefix = { Text("@", color = AgoCaramel) },
                singleLine = true,
                isError = usernameError != null,
                supportingText = usernameError?.let { msg -> { Text(msg, color = AgoCaramel) } },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup_username_input")
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(240) },
                label = { Text(strings.bio) },
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup_bio_input")
            )

            if (submitError != null) {
                Spacer(Modifier.height(10.dp))
                Text(submitError ?: "", color = AgoCaramel, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = {
                    SoundEffects.playClick()
                    submitError = null
                    val cleanUsername = username.trim().lowercase()
                    if (!cleanUsername.matches(Regex("^[a-z0-9_.]{3,30}$"))) {
                        usernameError = strings.usernameInvalid
                        return@Button
                    }
                    if (fullName.isBlank()) {
                        submitError = "Please enter your full name."
                        return@Button
                    }
                    isSaving = true
                    isChecking = true
                    scope.launch {
                        val available = repo.isUsernameAvailable(cleanUsername, uid)
                        isChecking = false
                        if (!available) {
                            isSaving = false
                            usernameError = strings.usernameTaken
                            return@launch
                        }
                        val res = repo.saveUserProfile(
                            fullName = fullName,
                            rawUsername = cleanUsername,
                            bio = bio,
                            photoBase64 = photoBase64
                        )
                        isSaving = false
                        res.onSuccess { onCompleted() }
                            .onFailure { submitError = it.localizedMessage ?: "Failed to save profile" }
                    }
                },
                enabled = !isSaving && !isChecking,
                colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("setup_save_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = AgoEspresso, strokeWidth = 2.dp)
                } else {
                    Text(strings.saveAndContinue, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
