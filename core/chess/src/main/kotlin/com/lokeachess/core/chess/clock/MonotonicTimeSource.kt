package com.lokeachess.core.chess.clock

import android.os.SystemClock

/**
 * Monotonic millisecond clock abstraction immune to wall-clock / NTP adjustments.
 */
interface MonotonicTimeSource {
    fun elapsedRealtimeMs(): Long
}

class AndroidMonotonicTimeSource : MonotonicTimeSource {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
}
