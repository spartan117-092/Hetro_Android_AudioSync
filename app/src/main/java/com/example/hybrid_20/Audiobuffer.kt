package com.example.hybrid_20

import java.util.concurrent.ConcurrentLinkedQueue

data class AudioPacket(
    val sequenceNumber: Long,
    val playTime: Long,
    val audioData: ByteArray
)

class AudioBufferManager {

    private val buffer = ConcurrentLinkedQueue<AudioPacket>()

    // Called from handleAudio()
    fun addPacket(packet: AudioPacket) {
        buffer.offer(packet)
    }


    // Called from playback thread later
    fun getNextPacket(): AudioPacket? {
        return buffer.poll()
    }

    // Peek without removing
    fun peekPacket(): AudioPacket? {
        return buffer.peek()
    }

    // Debug
    fun size(): Int {
        return buffer.size
    }

    // Clear everything (useful during reconnects)
    fun clear() {
        buffer.clear()
    }
}