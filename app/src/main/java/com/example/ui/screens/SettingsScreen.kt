package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.data.model.UserProfile
import com.example.localization.LocalAgoStrings
import com.example.localization.SupportedLanguages
import com.example.ui.components.AgoAvatar
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.SoundEffects
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    vm: AgoViewModel,
    myProfile: UserProfile,
    currentLanguageCode: String,
    currentDarkMode: Boolean,
    onBack: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onOpenQrCode: () -> Unit,
    onOpenCallHistory: () -> Unit,
    onOpenLightbox: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val privateAcct by vm.privateAccount.collectAsState()
    val allUsers by vm.allUsers.collectAsState()

    val soundOn = privateAcct?.soundEnabled ?: true
    val notificationsOn = privateAcct?.notificationsEnabled ?: true
    val darkModeOn = privateAcct?.darkMode ?: currentDarkMode
    val privateAccountOn = myProfile.privateAccount
    val blockedUids = privateAcct?.blockedUids ?: emptyList()

    val activeLanguageName = SupportedLanguages.firstOrNull { it.code == currentLanguageCode }?.nativeName
        ?: "English"

    var showBlockedDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    SoundEffects.playClick()
                    onBack()
                },
                modifier = Modifier.testTag("settings_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = strings.settings,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Profile Summary Card
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AgoAvatar(
                            photoBase64 = myProfile.photoBase64,
                            contentDescription = myProfile.fullName,
                            size = 56.dp,
                            ringColor = AgoCaramel,
                            onLongPressOpenLightbox = onOpenLightbox
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = myProfile.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "@${myProfile.username}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AgoCaramel
                            )
                            val email = privateAcct?.email?.ifBlank { Firebase.auth.currentUser?.email ?: "" }
                                ?: Firebase.auth.currentUser?.email.orEmpty()
                            if (email.isNotBlank()) {
                                Text(
                                    text = email,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                SoundEffects.playClick()
                                onOpenQrCode()
                            }
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = strings.qrCode, tint = AgoCaramel)
                        }
                    }
                }
            }

            // Experience & Appearance
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSwitchRow(
                            icon = Icons.Default.VolumeUp,
                            title = strings.sounds,
                            checked = soundOn,
                            testTag = "settings_sounds_switch",
                            onCheckedChange = { enabled ->
                                SoundEffects.enabled = enabled
                                if (enabled) SoundEffects.playClick()
                                scope.launch { vm.repo.updatePrivateSettings(soundEnabled = enabled) }
                            }
                        )
                        HorizontalDivider(color = AgoLatte)
                        SettingsSwitchRow(
                            icon = Icons.Default.Notifications,
                            title = strings.notifications,
                            checked = notificationsOn,
                            testTag = "settings_notifications_switch",
                            onCheckedChange = { enabled ->
                                SoundEffects.playClick()
                                scope.launch { vm.repo.updatePrivateSettings(notificationsEnabled = enabled) }
                            }
                        )
                        HorizontalDivider(color = AgoLatte)
                        SettingsSwitchRow(
                            icon = Icons.Default.DarkMode,
                            title = strings.darkMode,
                            checked = darkModeOn,
                            testTag = "settings_dark_mode_switch",
                            onCheckedChange = { enabled ->
                                SoundEffects.playClick()
                                scope.launch { vm.repo.updatePrivateSettings(darkMode = enabled) }
                            }
                        )
                        HorizontalDivider(color = AgoLatte)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    SoundEffects.playClick()
                                    onOpenLanguagePicker()
                                }
                                .padding(vertical = 10.dp)
                                .testTag("settings_language_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null, tint = AgoCaramel)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = strings.language,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = activeLanguageName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AgoCaramel,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = AgoCaramel)
                        }
                    }
                }
            }

            // Privacy & Social
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSwitchRow(
                            icon = Icons.Default.Lock,
                            title = strings.privateAccount,
                            checked = privateAccountOn,
                            testTag = "settings_private_account_switch",
                            onCheckedChange = { enabled ->
                                SoundEffects.playClick()
                                scope.launch { vm.repo.updatePrivateSettings(privateAccount = enabled) }
                            }
                        )
                        HorizontalDivider(color = AgoLatte)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    SoundEffects.playClick()
                                    showBlockedDialog = true
                                }
                                .padding(vertical = 10.dp)
                                .testTag("settings_blocked_users_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Block, contentDescription = null, tint = AgoCaramel)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = strings.blockedUsers,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(color = AgoCaramel, shape = RoundedCornerShape(12.dp)) {
                                Text(
                                    text = "${blockedUids.size}",
                                    color = AgoWhite,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = AgoLatte)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    SoundEffects.playClick()
                                    onOpenCallHistory()
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null, tint = AgoCaramel)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = strings.callHistory,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = AgoCaramel)
                        }
                    }
                }
            }

            // Log Out
            item {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        SoundEffects.playClick()
                        scope.launch {
                            vm.repo.setOnlineStatus(false)
                            signOutUser(credentialManager, scope)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AgoYellow,
                        contentColor = AgoEspresso
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("settings_logout_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.logout, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    if (showBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showBlockedDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(strings.blockedUsers) },
            text = {
                if (blockedUids.isEmpty()) {
                    Text("No blocked users.", color = MaterialTheme.colorScheme.onSurface)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        blockedUids.forEach { targetUid ->
                            val user = allUsers.firstOrNull { it.userId == targetUid }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AgoAvatar(
                                    photoBase64 = user?.photoBase64 ?: "",
                                    contentDescription = user?.fullName ?: "User",
                                    size = 38.dp,
                                    onLongPressOpenLightbox = onOpenLightbox
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user?.fullName ?: targetUid.take(10), style = MaterialTheme.typography.titleMedium)
                                    if (user != null) {
                                        Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = AgoCaramel)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch { vm.repo.toggleBlockUser(targetUid, blockedUids) }
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(strings.unblock, color = AgoEspresso)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlockedDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = AgoCaramel)
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AgoWhite,
                checkedTrackColor = AgoCaramel,
                uncheckedThumbColor = AgoEspresso,
                uncheckedTrackColor = AgoLatte
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
