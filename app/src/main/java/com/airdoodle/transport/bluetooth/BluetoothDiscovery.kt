package com.airdoodle.transport.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.RECEIVER_EXPORTED
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers

/**
 * Emits nearby Classic Bluetooth devices while Android discovery is active.
 * Discovery is intentionally scoped to the lobby; callers must cancel the
 * collection when leaving the screen or selecting a device.
 */
class BluetoothDiscovery(context: Context) {
    private val appContext = context.applicationContext

    data class NearbyDevice(
        val device: BluetoothDevice,
        val displayName: String
    )

    @RequiresPermission(allOf = [
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT
    ])
    fun discover(): Flow<NearbyDevice> = flow {
        val seenAddresses = mutableSetOf<String>()
        callbackFlow {
            requirePermission(Manifest.permission.BLUETOOTH_SCAN)
            requirePermission(Manifest.permission.BLUETOOTH_CONNECT)

            val adapter = BluetoothAdapter.getDefaultAdapter()
                ?: run {
                    close(IllegalStateException("Bluetooth is not available."))
                    return@callbackFlow
                }
            if (!adapter.isEnabled) {
                close(IllegalStateException("Bluetooth is turned off."))
                return@callbackFlow
            }

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action != BluetoothDevice.ACTION_FOUND) return
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE) as? BluetoothDevice
                        ?: return
                    val name = try {
                        device.name?.takeIf { it.isNotBlank() } ?: "Nearby Bluetooth device"
                    } catch (error: SecurityException) {
                        close(error)
                        return
                    }
                    trySend(NearbyDevice(device, name))
                }
            }

            val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
            ContextCompat.registerReceiver(appContext, receiver, filter, RECEIVER_EXPORTED)

            try {
                if (android.os.Build.VERSION.SDK_INT < 31 ||
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                ) {
                    adapter.cancelDiscovery()
                }
                if (!adapter.startDiscovery()) {
                    close(IllegalStateException("Bluetooth discovery could not start."))
                    return@callbackFlow
                }
            } catch (error: SecurityException) {
                close(error)
            }

            awaitClose {
                if (android.os.Build.VERSION.SDK_INT < 31 ||
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                ) {
                    try {
                        adapter.cancelDiscovery()
                    } catch (_: SecurityException) {
                    }
                }
                runCatching { appContext.unregisterReceiver(receiver) }
            }
        }.collect { nearbyDevice ->
            if (seenAddresses.add(nearbyDevice.device.address)) emit(nearbyDevice)
        }
    }.flowOn(Dispatchers.IO)

    private fun requirePermission(permission: String) {
        if (android.os.Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(appContext, permission) != PackageManager.PERMISSION_GRANTED
        ) throw SecurityException("Required Bluetooth permission has not been granted.")
    }
}
