package com.example.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.bluetooth.AgoBluetoothManager
import com.example.bluetooth.NearbyBluetoothDevice
import com.example.localization.LocalAgoStrings
import com.example.ui.theme.*
import com.example.util.SoundEffects
import kotlinx.coroutines.launch

@Composable
fun BluetoothShareDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAgoStrings.current
    val scope = rememberCoroutineScope()
    val btManager = remember { AgoBluetoothManager(context) }

    val devices by btManager.devices.collectAsState()
    val isScanning by btManager.isScanning.collectAsState()
    val progress by btManager.transferProgress.collectAsState()
    val status by btManager.transferStatus.collectAsState()

    var selectedDevice by remember { mutableStateOf<NearbyBluetoothDevice?>(null) }

    val requiredPerms = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
        }
    }

    var hasBtPerms by remember {
        mutableStateOf(
            requiredPerms.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        )
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasBtPerms = result.values.all { it }
        if (hasBtPerms) btManager.startScan()
    }

    val enableBtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (btManager.isBluetoothAvailableAndEnabled() && hasBtPerms) btManager.startScan()
    }

    LaunchedEffect(hasBtPerms) {
        if (hasBtPerms && btManager.isBluetoothAvailableAndEnabled()) {
            btManager.startScan()
        }
    }

    DisposableEffect(Unit) {
        onDispose { btManager.stopScan() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bluetooth, contentDescription = null, tint = AgoCaramel)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.bluetoothShareTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (!hasBtPerms) {
                    Button(
                        onClick = { permLauncher.launch(requiredPerms) },
                        colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Allow Bluetooth Scan") }
                } else if (!btManager.isBluetoothAvailableAndEnabled()) {
                    Button(
                        onClick = { enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                        colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Turn On Bluetooth") }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isScanning) "Scanning nearby devices..." else "Nearby Devices (${devices.size})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AgoCaramel
                        )
                        IconButton(onClick = { btManager.startScan() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Rescan", tint = AgoCaramel)
                        }
                    }

                    if (progress != null) {
                        Spacer(Modifier.height(10.dp))
                        val pct = ((progress ?: 0f) * 100).toInt()
                        Text(
                            text = if (pct >= 100) strings.appSentSuccess else "Sending AGO APK... $pct%",
                            fontWeight = FontWeight.Bold,
                            color = AgoEspresso
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { progress ?: 0f },
                            color = AgoCaramel,
                            trackColor = AgoLatte,
                            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                        )
                        if (status == strings.appSentSuccess) {
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = AgoCaramel)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.appSentSuccess, color = AgoCaramel, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false).heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(devices, key = { it.address }) { dev ->
                            Surface(
                                color = AgoLatte.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        SoundEffects.playClick()
                                        btManager.resetTransferState()
                                        selectedDevice = dev
                                    }
                                    .testTag("bt_device_${dev.address}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.size(40.dp).clip(CircleShape).background(AgoWhite),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Bluetooth, contentDescription = null, tint = AgoCaramel)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dev.name, style = MaterialTheme.typography.titleMedium, color = AgoEspresso)
                                        Text("${dev.address}${if (dev.bonded) " • Paired" else ""}", style = MaterialTheme.typography.labelSmall, color = AgoCaramel)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.SignalCellularAlt, contentDescription = null, tint = AgoCaramel, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("${dev.rssi} dBm", style = MaterialTheme.typography.labelSmall, color = AgoEspresso)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedDevice?.let { dev ->
        AlertDialog(
            onDismissRequest = { selectedDevice = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Connected to ${dev.name}") },
            text = { Text("Send the AGO APK installer to ${dev.name} over Bluetooth?") },
            confirmButton = {
                Button(
                    onClick = {
                        val target = dev
                        selectedDevice = null
                        scope.launch { btManager.sendAgoApkToDevice(target) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AgoYellow, contentColor = AgoEspresso),
                    modifier = Modifier.testTag("bt_confirm_send_button")
                ) { Text(strings.confirmSend) }
            },
            dismissButton = {
                TextButton(onClick = { selectedDevice = null }) { Text(strings.cancel) }
            }
        )
    }
}
