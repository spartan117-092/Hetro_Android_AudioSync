package com.example.hybrid_20

import android.content.ContentValues
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.content.ContentValues.TAG

class AudioReceiver(
    // private val manager: AudioBufferManager,
    // private val player: AudioStreamPlayer,
    private val audioStats: AudioStats,
    private val audiobuffer: AudioBufferManager
) {
    //    companion object{
    private val TAG = "AudioReceiverDebug"

    //    private const val PACKET_SYNC = 1
//    private const val PACKET_START = 2
//    private const val PACKET_AUDIO = 3}
    suspend fun startServer(port: Int) {
        withContext(Dispatchers.IO) {
            try {
                val serverSocket = ServerSocket(port)
                Log.d(TAG, "Server listening on port $port")

                while (true) {
                    val socket = serverSocket.accept()
                    socket.tcpNoDelay = true
                    Log.d(TAG, "CONNECTED: ${socket.inetAddress}")

                    handleClient(socket)

                }
            } catch (e: Exception) {
                Log.e(TAG, "Server Error: ${e.message}")
            }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            val inputStream: InputStream = socket.getInputStream()
            val outputStream: OutputStream = socket.getOutputStream()
            val buffer = ByteArray(4096)


            // =========================================================
            // PHASE 1 : TIME SYNC
            // =========================================================

            // Execute time sync validation
            while (true) {
                processPacket(audiobuffer,audioStats,socket)
            }

            // =========================================================
            // PHASE 2 : (Data Streaming Loop could go here)
            // =========================================================

        } catch (e: Exception) {
            Log.e(TAG, "Client Handling Error: ${e.message}")
        } finally {
            try {
                if (!socket.isClosed) {
                    socket.close()
                }
            } catch (ex: Exception) {
                // Suppress closing exceptions
            }
        }
    }
}
fun handleSync(audiostats: AudioStats,
    inputStream: InputStream,
    size: Int
) {

    if (size != 8) {
        Log.e(TAG, "Invalid SYNC packet size")
        return
    }

    val payload = ByteArray(size)

    readExact(inputStream, payload)

    val masterTime = ByteBuffer
        .wrap(payload)
        .order(ByteOrder.BIG_ENDIAN)
        .long

    performTimeSync(audiostats,masterTime)

    Log.d(TAG, "SYNC received: $masterTime")
}
fun performTimeSync(audiostats: AudioStats,
                    masterTime: Long
) {
    TimeSync.updateOffset(masterTime)
    audiostats.sync = true
    Log.d(TAG, "Time Sync Updated")
    Log.d(TAG, "Master Time = $masterTime")
    Log.d(TAG, "Local Time = ${System.currentTimeMillis()}")
//    Log.d(TAG, "Offset = ${TimeSync.offset}")
}

fun readExact(
    inputStream: InputStream,
    buffer: ByteArray
) {

    var offset = 0

    while (offset < buffer.size) {

        val read = inputStream.read(
            buffer,
            offset,
            buffer.size - offset
        )

        if (read < 0) {
            throw IOException("Connection closed")
        }

        offset += read
    }
}

private const val PACKET_SYNC = 1
private const val PACKET_START = 2
private const val PACKET_AUDIO = 3

fun processPacket(audiobuffer: AudioBufferManager, audiostats: AudioStats, socket: Socket) {

    val inputStream = socket.getInputStream()

    // Read Header
    val header = ByteArray(5)

    readExact(inputStream, header)

    val type = header[0].toInt() and 0xFF

    val size = ByteBuffer
        .wrap(header, 1, 4)
        .order(ByteOrder.BIG_ENDIAN)
        .int

    when (type) {

        PACKET_SYNC -> {
            handleSync(audiostats,inputStream, size)
        }

        PACKET_START -> {
            handleStart(audiostats,inputStream, size)
        }

        PACKET_AUDIO -> {
            handleAudio(audiostats,audiobuffer,inputStream, size)
        }

        else -> {
            throw IllegalArgumentException(
                "Unknown Packet Type: $type"
            )
        }
    }
}
fun handleStart(audiostats: AudioStats,
                inputStream: InputStream,
                size: Int
) {
    if (size != 8) {
        Log.e(TAG, "Invalid START packet size")
        return
    }

    val payload = ByteArray(8)
    readExact(inputStream, payload)

    val triggerTime = ByteBuffer
        .wrap(payload)
        .order(ByteOrder.BIG_ENDIAN)
        .long

    audiostats.startTime = triggerTime
    audiostats.diff = (triggerTime-TimeSync.getMasterTime())/1000000.0.toLong()
    audiostats.started = true

    Log.d(TAG, "START received (play at): $triggerTime")
}
fun handleAudio(audioStats: AudioStats,audiobuffer: AudioBufferManager,
    inputStream: InputStream,
    size: Int
) {

    if (size < 16) {
        Log.e(TAG, "Invalid AUDIO packet size")
        return
    }

    val payload = ByteArray(size)

    readExact(inputStream, payload)

    val buffer = ByteBuffer
        .wrap(payload)
        .order(ByteOrder.BIG_ENDIAN)

    val sequenceNumber = buffer.long
    val playTime = buffer.long

    val audioData = ByteArray(size - 16)

    buffer.get(audioData)

//    Log.d(
//        TAG,
//        "Audio Packet seq=$sequenceNumber playTime=$playTime bytes=${audioData.size}"
//    )

    // TODO: Push to AudioBufferManager

    audiobuffer.addPacket(AudioPacket(
        sequenceNumber,
        playTime,
        audioData))
    audioStats.data = audiobuffer.size().toLong()
}