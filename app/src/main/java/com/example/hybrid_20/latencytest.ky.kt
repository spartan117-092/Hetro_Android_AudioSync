package com.example.hybrid_20

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.media.AudioTimestamp
import android.util.Log
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.platform.LocalGraphicsContext
import kotlinx.coroutines.delay
import kotlin.concurrent.thread
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.annotation.SuppressLint
import android.media.AudioRecord
import android.media.MediaRecorder

class TestPlayer(
    private val audiobuffer: AudioBufferManager,
    private val audioStats: AudioStats,
    private val scope: CoroutineScope
) {

    private lateinit var audioTrack: AudioTrack
    private var playbackJob: Job? = null
    private var firstMeasurementDone = false
    private val timestamp = AudioTimestamp()

    private val silence = ByteArray(1024)


    fun start() {

    val minBufferSize = AudioTrack.getMinBufferSize(
        48000,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    )

    audioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setSampleRate(48000)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
        )
        .setBufferSizeInBytes(minBufferSize)
        .build()

    audioStats.buffersize = minBufferSize.toLong()

    audioTrack.play()
    audioStats.Audioengine = true

    playbackJob = scope.launch(Dispatchers.IO) {
        testloop()
    }
}
    private fun testloop(){
        var flag1 = System.nanoTime()
        var frmwritn = 0L
        while(true){
            audioTrack.write(silence,0,silence.size)
            frmwritn+=silence.size/2
            if((flag1-System.nanoTime())/1000000000>5){
                audioTrack.getTimestamp(timestamp)
                Log.d("Breaking silence","${timestamp.nanoTime},${timestamp.framePosition}")
                break
            }
        }
        while(true){
            audioTrack.getTimestamp(timestamp)
            var ptr1 =timestamp.nanoTime
            var frm1 = timestamp.framePosition
            Log.d("Breaking silence","${timestamp.nanoTime},total frames written -> $frmwritn,currentframe->$frm1")
            audioTrack.write(silence,0,silence.size)
            frmwritn+=silence.size/2
            audioTrack.getTimestamp(timestamp)
            var ptr2 = timestamp.nanoTime
            var frm2 = timestamp.framePosition
            Log.d("Final loops","timediff->${(ptr2-ptr1)/1000000.0},current frame->$frm2,frameswritten->$frmwritn")
        }



    }




private fun playbackLoop() {
    audioStats.Audioengine = true
    audioTrack.play()

    // Track how many frames we have intentionally skipped/thrown away
    var cleanDroppedFrames = 0L

    while (audioStats.Audioengine) {
        val pkt = audiobuffer.peekPacket()
        val currentTime = TimeSync.getMasterTime()

        if (pkt != null && currentTime >= audioStats.startTime) {
            audioStats.istrigged = true

            while (audioStats.Audioengine) {
                val packet = audiobuffer.getNextPacket()

                if (packet != null) {
                    audioTrack.write(packet.audioData, 0, packet.audioData.size)

                    if (audioTrack.getTimestamp(timestamp)) {

                        // CRITICAL CORRECTION: Add cleanDroppedFrames to framePosition.
                        // This accounts for the missing frames we threw away!
                        val virtualFramePosition = timestamp.framePosition + cleanDroppedFrames

                        val timeframe = timestamp.nanoTime - (virtualFramePosition * 1000000L / 48L) + TimeSync.getoffset()

                        val errorInNano = timeframe - audioStats.startTime
                        val errorInMs = errorInNano / 1000000L
                        audioStats.timediff = errorInMs
                        audioStats.timediff = errorInNano
                        Log.d("SYNC_TRACK", "Current stream sync error: $errorInMs ms")

                        // Active Correction Check (Assuming corrected clock signs)
                        if (errorInMs > 20) {
                            val packetsToDrop = (errorInMs / 43).toInt()
                            if (packetsToDrop > 0) {
                                Log.w("SYNC_CORRECT", "Lag detected. Purging $packetsToDrop packets!")

                                repeat(packetsToDrop) {
                                    val dropped = audiobuffer.getNextPacket()
                                    if (dropped != null) {
                                        // Update our mathematical reference frame instantly
                                        cleanDroppedFrames += 2048L
                                    }
                                }
                            }
                        }
                    }
                } else {
                    break
                }
            }
//            } else {
//                audioTrack.write(silence, 0, silence.size)
//                try { Thread.sleep(10) } catch (e: Exception) {}
        }
    }
}}