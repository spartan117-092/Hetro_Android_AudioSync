package com.example.hybrid_20

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AudioPlayer(
    private val audiobuffer: AudioBufferManager,
    private val audioStats: AudioStats,
    private val scope: CoroutineScope
) {
    companion object {
        init { System.loadLibrary("hybrid_audio") }
    }

    private var pumpJob: Job? = null
    private var monitorJob: Job? = null
    private var triggerJob: Job? = null

    fun start() {
        if (!nativeStart()) {
            Log.e("AudioPlayer", "Native engine failed to start")
            return
        }
        audioStats.Audioengine = true
        audioStats.buffersize = nativeGetBufferFrames().toLong()
        Log.d("AudioPlayer", "Oboe started. Buffer frames = ${audioStats.buffersize}")

        // ── 1. Pump packets from AudioBufferManager → native ring buffer ──
        pumpJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val pkt = audiobuffer.getNextPacket()
                if (pkt != null) {
                    var pushed = 0
                    while (pushed < pkt.audioData.size && isActive) {
                        val n = nativePushAudio(
                            pkt.audioData, pushed, pkt.audioData.size - pushed
                        )
                        if (n == 0) delay(1)   // queue full → wait
                        else pushed += n
                    }
                } else {
                    delay(2)
                }
            }
        }

        // ── 2. Push trigger + master-clock offset to native every 50 ms ──
        triggerJob = scope.launch(Dispatchers.Default) {
            var lastStart = 0L
            while (isActive) {
                nativeSetMasterOffset(TimeSync.getoffset())
                val st = audioStats.startTime
                if (st != lastStart) {
                    nativeSetStartTime(st)
                    lastStart = st
                }
                delay(20)
            }
        }

        // ── 3. Mirror native state into audioStats for UI ──
        monitorJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                audioStats.timediff = nativeGetLatencyMs().toLong()   // ms
                audioStats.istrigged = nativeIsTriggered()
                delay(30)
            }
        }
    }

    fun stop() {
        pumpJob?.cancel(); triggerJob?.cancel(); monitorJob?.cancel()
        nativeStop()
        audioStats.Audioengine = false
    }

    /** Live write-to-speaker latency in milliseconds. */
    fun getLatencyMs(): Double = nativeGetLatencyMs()

    // ─── JNI ───
    private external fun nativeStart(): Boolean
    private external fun nativeStop()
    private external fun nativePushAudio(data: ByteArray, offset: Int, len: Int): Int
    private external fun nativeSetStartTime(masterNs: Long)
    private external fun nativeSetMasterOffset(offsetNs: Long)
    private external fun nativeGetLatencyMs(): Double
    private external fun nativeIsTriggered(): Boolean
    private external fun nativeGetBufferFrames(): Int
}