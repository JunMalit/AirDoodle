package com.airdoodle.transport.bluetooth

import android.bluetooth.BluetoothSocket
import com.airdoodle.transport.protocol.FrameCodec
import com.airdoodle.transport.protocol.ProtocolEnvelope
import com.airdoodle.transport.protocol.ProtocolJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException

/**
 * One reader at a time and serialized writes per RFCOMM socket.
 * The owner is responsible for running readNext() in a lifecycle-managed job.
 */
class BluetoothPeerConnection internal constructor(
    private val socket: BluetoothSocket
) : Closeable {
    private val writeMutex = Mutex()
    @Volatile private var closed = false

    val remoteName: String?
        get() = runCatching { socket.remoteDevice.name }.getOrNull()

    suspend fun readNext(): ProtocolEnvelope? = withContext(Dispatchers.IO) {
        check(!closed) { "Connection is closed." }
        val frame = FrameCodec.readFrame(socket.inputStream) ?: return@withContext null
        try {
            ProtocolJson.decode(frame)
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid AirDoodle protocol frame.", error)
        } catch (error: kotlinx.serialization.SerializationException) {
            throw IOException("Malformed AirDoodle JSON message.", error)
        }
    }

    suspend fun send(envelope: ProtocolEnvelope) {
        val bytes = ProtocolJson.encode(envelope)
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                check(!closed) { "Connection is closed." }
                FrameCodec.writeFrame(socket.outputStream, bytes)
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { socket.close() }
    }
}
