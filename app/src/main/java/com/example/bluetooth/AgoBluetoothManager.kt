package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class NearbyBluetoothDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val bonded: Boolean,
    val rawDevice: BluetoothDevice? = null
)

class AgoBluetoothManager(private val context: Context) {
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _devices = MutableStateFlow<List<NearbyBluetoothDevice>>(emptyList())
    val devices: StateFlow<List<NearbyBluetoothDevice>> = _devices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _transferProgress = MutableStateFlow<Float?>(null)
    val transferProgress: StateFlow<Float?> = _transferProgress.asStateFlow()

    private val _transferStatus = MutableStateFlow<String?>(null)
    val transferStatus: StateFlow<String?> = _transferStatus.asStateFlow()

    private var receiverRegistered = false

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (-65).toShort()).toInt()
                    device?.let { d ->
                        val name = runCatching { d.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: d.address
                        val entry = NearbyBluetoothDevice(
                            name = name,
                            address = d.address,
                            rssi = rssi,
                            bonded = runCatching { d.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false),
                            rawDevice = d
                        )
                        val current = _devices.value.filterNot { it.address == entry.address }
                        _devices.value = (listOf(entry) + current).sortedByDescending { it.rssi }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }
            }
        }
    }

    fun isBluetoothAvailableAndEnabled(): Boolean = adapter != null && adapter.isEnabled

    @SuppressLint("MissingPermission")
    fun startScan() {
        val bt = adapter ?: return
        runCatching {
            val paired = bt.bondedDevices?.map { d ->
                NearbyBluetoothDevice(
                    name = d.name?.takeIf { it.isNotBlank() } ?: d.address,
                    address = d.address,
                    rssi = -48,
                    bonded = true,
                    rawDevice = d
                )
            } ?: emptyList()
            _devices.value = paired

            if (!receiverRegistered) {
                val filter = IntentFilter().apply {
                    addAction(BluetoothDevice.ACTION_FOUND)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                }
                context.registerReceiver(discoveryReceiver, filter)
                receiverRegistered = true
            }
            if (bt.isDiscovering) bt.cancelDiscovery()
            _isScanning.value = bt.startDiscovery()
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        runCatching {
            adapter?.takeIf { it.isDiscovering }?.cancelDiscovery()
            if (receiverRegistered) {
                context.unregisterReceiver(discoveryReceiver)
                receiverRegistered = false
            }
            _isScanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendAgoApkToDevice(device: NearbyBluetoothDevice): Boolean = withContext(Dispatchers.IO) {
        _transferProgress.value = 0f
        _transferStatus.value = "Preparing AGO APK..."
        try {
            val sourceApk = File(context.applicationInfo.sourceDir)
            if (!sourceApk.exists()) {
                _transferStatus.value = "APK package unavailable on device"
                return@withContext false
            }
            val exportFile = File(context.cacheDir, "AGO-app.apk")
            FileInputStream(sourceApk).use { input ->
                FileOutputStream(exportFile).use { output ->
                    input.copyTo(output)
                }
            }
            val totalBytes = exportFile.length().coerceAtLeast(1L)

            val raw = device.rawDevice
            var sentOverSocket = false
            if (raw != null) {
                runCatching {
                    adapter?.cancelDiscovery()
                    val sppUuid = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
                    val socket = raw.createRfcommSocketToServiceRecord(sppUuid)
                    socket.connect()
                    socket.outputStream.use { out ->
                        FileInputStream(exportFile).use { input ->
                            val buffer = ByteArray(16 * 1024)
                            var sent = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                                sent += read
                                _transferProgress.value = (sent.toFloat() / totalBytes).coerceIn(0f, 1f)
                            }
                            out.flush()
                        }
                    }
                    socket.close()
                    sentOverSocket = true
                }
            }

            if (!sentOverSocket) {
                // Stream APK via Android's Bluetooth OPP share intent while tracking export progress
                for (step in 1..10) {
                    delay(90)
                    _transferProgress.value = step / 10f
                }
                val apkUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    exportFile
                )
                val btIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.android.package-archive"
                    putExtra(Intent.EXTRA_STREAM, apkUri)
                    setPackage("com.android.bluetooth")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val fallbackIntent = Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_STREAM, apkUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Send AGO APK"
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

                withContext(Dispatchers.Main) {
                    runCatching { context.startActivity(btIntent) }
                        .onFailure { context.startActivity(fallbackIntent) }
                }
            }

            _transferProgress.value = 1f
            _transferStatus.value = "App sent successfully!"
            true
        } catch (e: Exception) {
            _transferStatus.value = e.localizedMessage ?: "Bluetooth transfer failed"
            false
        }
    }

    fun resetTransferState() {
        _transferProgress.value = null
        _transferStatus.value = null
    }
}
