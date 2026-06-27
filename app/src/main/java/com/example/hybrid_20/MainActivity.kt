package com.example.hybrid_20

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var audioStats: AudioStats
    private lateinit var reciver: AudioReceiver
    private lateinit var audiobuffer: AudioBufferManager
    private lateinit var audioPlayer: AudioPlayer

    // -------------------------
    // Permission launcher
    // -------------------------
    private val requestMicPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->

            if (granted) {
                Log.d("MIC_PERMISSION", "GRANTED")
                startAudioSystem()
            } else {
                Log.d("MIC_PERMISSION", "DENIED")
            }
        }

    // -------------------------
    // SINGLE SAFE ENTRY POINT
    // -------------------------
    private fun startAudioSystem() {

        // prevent double start (important safety guard)
        if (::audioPlayer.isInitialized) return

        audioPlayer = AudioPlayer(audiobuffer, audioStats, lifecycleScope)
        audioPlayer.start()

        lifecycleScope.launch {

            val port = 8888

            launch(Dispatchers.IO) {
                reciver.startServer(port)
            }

            ConnectionManager.registerAudioService(
                this@MainActivity,
                port,
                audioStats
            )
        }
    }

    // -------------------------
    // UI state
    // -------------------------
    var isServiceRegistered by mutableStateOf(false)
    var diff by mutableStateOf(0L)
    var synced by mutableStateOf(false)
    var starttime by mutableStateOf(0L)
    var Trecvd by mutableStateOf(false)
    var data by mutableStateOf(0L)
    var trigged by mutableStateOf(false)
    var current by mutableStateOf(0L)
    var dif by mutableStateOf(0L)
    var bffrsz by mutableStateOf(0L)
    var nano by mutableStateOf(0L)
    var frame by mutableStateOf(0L)
    var t1 by mutableStateOf(0L)
    var audiotime by mutableStateOf(false)
    var timediff by mutableStateOf(0L)
    var audioengine by mutableStateOf(false)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // -------------------------
        // INIT ONLY (safe stage)
        // -------------------------
        audioStats = AudioStats()
        audiobuffer = AudioBufferManager()
        reciver = AudioReceiver(audioStats, audiobuffer)

        Log.d("Main", "Checking permission")
        startAudioSystem()

        // -------------------------
        // UI
        // -------------------------
        setContent {

            LaunchedEffect(Unit) {
                while (true) {

                    synced = audioStats.sync
                    Trecvd = audioStats.started
                    starttime = audioStats.startTime
                    isServiceRegistered = audioStats.isserviceregisterd
                    data = audioStats.data
                    trigged = audioStats.istrigged
                    bffrsz = audioStats.buffersize
                    nano = audioStats.nanotime
                    frame = audioStats.frame
                    t1 = audioStats.hardwarelatency
                    audiotime = audioStats.audiotimestamp
                    audioengine = audioStats.Audioengine
                    current = TimeSync.getMasterTime()
                    timediff = audioStats.timediff
                    diff = audioStats.diffnano
                    dif = if (Trecvd) audioStats.diff else 0

                    delay(30)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF050505)),
                contentAlignment = Alignment.Center
            ) {

                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .padding(16.dp)
                        .border(3.dp, Color.Yellow)
                        .background(Color.DarkGray)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {

                    Text("Start Time: $starttime", color = Color.White)
                    Text("Packets: $data", color = Color.White)
                    Text("Current: $current", color = Color.White)
                    Text("Diff: $dif", color = Color.White)
                    Text("Buffer: $bffrsz", color = Color.White)
                    Text("Frame: $frame", color = Color.White)
                    Text("Latency: $t1", color = Color.White)
                    Text("Audio TS: $audiotime", color = Color.White)
                    Text("timedelay: $timediff and in nanosec: $diff", color = Color.White)

                    Spacer(modifier = Modifier.height(10.dp))

                    StatusLed(
                        isOn = isServiceRegistered,
                        onText = "wifi connection",
                        offText = "wifi connection",
                        onColor = Color(0xFF00E676),
                        offColor = Color(0xFFFF5252),
                        modifier = Modifier.background(Color(0xFF342164))
                    )

                    StatusLed(
                        isOn = synced,
                        onText = "sync packet",
                        offText = "sync packet",
                        onColor = Color(0xFF00E676),
                        offColor = Color(0xFFFF5252),
                        modifier = Modifier.background(Color(0xFF342164))
                    )

                    StatusLed(
                        isOn = Trecvd,
                        onText = "trigerrrecive",
                        offText = "trigerrrecive",
                        onColor = Color(0xFF00E676),
                        offColor = Color(0xFFFF5252),
                        modifier = Modifier.background(Color(0xFF342164))
                    )

                    StatusLed(
                        isOn = trigged,
                        onText = "triggerpoint",
                        offText = "triggerpoint",
                        onColor = Color(0xFF00E676),
                        offColor = Color(0xFFFF5252),
                        modifier = Modifier.background(Color(0xFF342164))
                    )
                    StatusLed(
                        isOn = audioengine,
                        onText = "audioengine",
                        offText = "audioengine",
                        onColor = Color(0xFF00E676),
                        offColor = Color(0xFFFF5252),
                        modifier = Modifier.background(Color(0xFF342164))
                    )

                }
            }
        }
    }
}