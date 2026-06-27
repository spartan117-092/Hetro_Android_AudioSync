package com.example.hybrid_20

import android.util.Log

/**
 * Handles the synchronization between the PC Master Clock and this Android device.
 * Updated to use pure Nanosecond Monotonic Clock for sub-millisecond stability.
 */
object TimeSync {
    private const val TAG = "TimeSync"

    // Tracks the offset in nanoseconds. Volatile ensures visibility across threads.
    @Volatile
    private var timeOffset: Long = 0

    /**
     * Updates the local offset using the monotonic nanosecond clock.
     * @param pcTime The nanosecond timestamp sent by the PC.
     * @param estimatedLatency The estimated one-way trip time in nanoseconds.
     * Defaults to 3ms converted to nanoseconds (3_000_000 ns).
     */
    fun updateOffset(pcTime: Long, estimatedLatency: Long = 3_000_000L) {
        // Read the exact nanosecond monotonic boot time at arrival
        val localTimeAtArrival = System.nanoTime()

        // True Master Time = PC timestamp + travel time
        val adjustedMasterTime = pcTime + estimatedLatency

        // Offset = The gap between PC's stopwatch and Phone's stopwatch
        timeOffset = adjustedMasterTime - localTimeAtArrival


        val offsetInMs = timeOffset / 1_000_000.0
        Log.d(TAG, "Sync successful. Offset: $offsetInMs ms ($timeOffset ns). Using Monotonic Nanosecond Clock.")
    }

    /**
     * Returns the current time as if this phone were running the PC's clock.
     * Output is strictly in NANOSECONDS.
     */
    fun getMasterTime(): Long {
        return System.nanoTime() + timeOffset
    }

    /**
     * Waiting function with "Busy-Wait" for final 10ms to ensure
     * microsecond-accurate lever flipping.
     * @param targetMasterTime Target execution time in nanoseconds.
     */
    fun waitUntil(targetMasterTime: Long) {
        // Convert 10ms boundary into nanoseconds
        val tenMillisecondsInNs = 10_000_000L

        while (true) {
            val currentTime = getMasterTime()
            val diff = targetMasterTime - currentTime

            if (diff <= 0) break // Target reached

            if (diff > tenMillisecondsInNs) {
                // For long waits, sleep to save CPU/Battery
                try {
                    Thread.sleep(1)
                } catch (e: InterruptedException) {
                    // Handle potential thread interruptions safely
                    Thread.currentThread().interrupt()
                    break
                }
            }
            // For the last 10ms, we just loop (busy-wait) for maximum precision
        }
    }
    fun getoffset(): Long {
        return timeOffset
    }
}
