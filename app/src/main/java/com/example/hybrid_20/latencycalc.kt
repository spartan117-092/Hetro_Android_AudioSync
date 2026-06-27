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

val silence = ByteArray(4096)
class latencycalc(
    private val audiobuffer: AudioBufferManager,
    private val audioStats: AudioStats,
    private val scope: CoroutineScope
) {

    private lateinit var audioTrack: AudioTrack
    private var playbackJob: Job? = null
    private var firstMeasurementDone = false
    private val timestamp = AudioTimestamp()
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
        audioStats.buffersize=minBufferSize.toLong()

        audioTrack.play()

        audioStats.Audioengine = true




        playbackJob = scope.launch(Dispatchers.IO) {
            playbackLoop()
        }
    }
    private fun playbackLoop() {

        while (true) {


            val currentTime = TimeSync.getMasterTime()
            val bufferLatencyMs =
                audioStats.buffersize.toDouble() * 1000.0 / 96000.0

            val compensatedStartTime =
                audioStats.startTime - bufferLatencyMs.toLong()

            var preframe = 0L
            val ts = AudioTimestamp()
            while(true){
                audioTrack.write(
                    silence,
                    0,
                    silence.size
                )
                if (audioTrack.getTimestamp(ts)) {
                    Log.d(
                        "PRE_WRITE",
                        "frame=${ts.framePosition}"
                    )
                    preframe = ts.framePosition.toLong()
                    if(preframe>audioStats.buffersize){break}
                }
                else{
                    continue
                }
            }

            val timeflag1 = System.nanoTime()
            Log.d("FLAG1","timestamp1")
            while(true) {
                Log.d("audiowrite", "silencewriting")
                audioTrack.write(
                    silence,
                    0,
                    silence.size
                )

                audioStats.audiotimestamp = audioTrack.getTimestamp(timestamp)
                if (audioStats.audiotimestamp) {
                    Log.d("audiotimestamp", "checking time")
//                    val timeflag2 = timestamp.nanoTime

                    audioStats.postion = timestamp.framePosition

//                        audioStats.diff = timeflag1 - timeflag2
//                        val diff = (timeflag2 - timeflag1) / 1000000.0
//                        Log.d(
//                            "TS",
//                            "diff=$diff t1=$timeflag1 t2=$timeflag2 frame=${audioStats.postion}"
//                        )

                    if (audioStats.postion > audioStats.buffersize / 2) {

                        Log.d("breakhappens", "${audioStats.postion},${audioStats.buffersize / 2}")
                        break
//                    }
                    }

                }}
            val frame0Nano =
                timestamp.nanoTime -
                        ((audioStats.postion - preframe) * 1_000_000_000L / 48000L)
            val latencyMs =
                (frame0Nano - timeflag1) / 1_000_000.0
            audioStats.hardwarelatency = latencyMs.toLong()
            Log.d("latencyms", "$latencyMs")
            Log.d(
                "CHECK",
                "pre=$preframe post=${audioStats.postion}"
            )
            Log.d("FINAL", "DONE")
            break}}}