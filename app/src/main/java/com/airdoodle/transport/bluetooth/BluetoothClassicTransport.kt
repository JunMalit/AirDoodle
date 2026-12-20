package com.airdoodle.transport.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.Manifest
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.util.UUID

/**
 * Minimal Bluetooth Classic RFCOMM transport primitives.
 *
 * Permission requests and UI state belong to the Android UI layer. Callers
 * must check/request the Android 12+ runtime permissions before using methods.
 */
class BluetoothClassicTransport(context: Context) {
    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter?
        get() = BluetoothAdapter.getDefaultAdapter()

    companion object {
        // AirDoodle-owned UUID. Keep stable across app releases.
        val SERVICE_UUID: UUID = UUID.fromString("8f4d6e2a-7c31-4b95-a2e8-6d0f1c9b7354")
        const val SERVICE_NAME = "AirDoodle"
    }

    fun isAvailable(): Boolean = adapter != null
    fun isEnabled(): Boolean = adapter?.isEnabled == true

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    fun bondedDevices(): List<BluetoothDevice> {
        requireConnectPermission()
        return adapter?.bondedDevices
            ?.sortedBy { runCatching { it.name ?: "" }.getOrDefault("") }
            ?.toList()
            ?: emptyList()
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    @Throws(IOException::class)
    suspend fun connect(device: BluetoothDevice): BluetoothPeerConnection =
        withContext(Dispatchers.IO) {
            requireConnectPermission()
            val bluetoothAdapter = adapter ?: throw IOException("Bluetooth is not available.")
            if (!bluetoothAdapter.isEnabled) throw IOException("Bluetooth is turned off.")
            // Cancel discovery only when the runtime scan permission is still present.
            if (android.os.Build.VERSION.SDK_INT < 31 ||
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
            ) {
                bluetoothAdapter.cancelDiscovery()
            }
            val socket = device.createRfcommSocketToServiceRecord(SERVICE_UUID)
            try {
                socket.connect()
                BluetoothPeerConnection(socket)
            } catch (error: Exception) {
                runCatching { socket.close() }
                throw IOException("Could not connect to the selected AirDoodle host.", error)
            }
        }

    @RequiresPermission(allOf = [
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_ADVERTISE
    ])
    @Throws(IOException::class)
    fun openServer(): BluetoothHostListener {
        requireConnectPermission()
        requireAdvertisePermission()
        val bluetoothAdapter = adapter ?: throw IOException("Bluetooth is not available.")
        if (!bluetoothAdapter.isEnabled) throw IOException("Bluetooth is turned off.")
        val server = bluetoothAdapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
        return BluetoothHostListener(server)
    }

    private fun requireConnectPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) throw SecurityException("Bluetooth connect permission has not been granted.")
    }

    private fun requireAdvertisePermission() {
        if (android.os.Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED
        ) throw SecurityException("Bluetooth advertise permission has not been granted.")
    }
}

class BluetoothHostListener internal constructor(
    private val serverSocket: BluetoothServerSocket
) : Closeable {
    @Volatile private var closed = false

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    suspend fun accept(): BluetoothPeerConnection = withContext(Dispatchers.IO) {
        check(!closed) { "Host listener is closed." }
        BluetoothPeerConnection(serverSocket.accept())
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { serverSocket.close() }
    }
}
