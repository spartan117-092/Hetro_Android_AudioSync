package com.example.hybrid_20

class AudioStats {
    @Volatile var isStreaming = false
    @Volatile var bufferSize = 0
    @Volatile var isserviceregisterd = false
    @Volatile var triggered = false
    @Volatile var hasdata = false
    @Volatile var sync = false

    @Volatile var startTime: Long = 0
    @Volatile var started: Boolean = false

    @Volatile var data:Long = 0
    @Volatile var istrigged = false
    @Volatile var diff = 110L

    @Volatile var Audioengine = false
    @Volatile var buffersize = 0L
    @Volatile var nanotime = 0L
    @Volatile var frame = 0L
    @Volatile var hardwarelatency = 0L
//    @Volatile var t2 = 101L
    @Volatile var audiotimestamp = false
    @Volatile var postion = 0L
    @Volatile var timediff = 0L
    @Volatile var diffnano = 0L



}