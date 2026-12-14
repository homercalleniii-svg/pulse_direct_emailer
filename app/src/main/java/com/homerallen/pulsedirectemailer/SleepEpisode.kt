package com.homerallen.pulsedirectemailer

data class Episode(val start: Long = -1, val last: Long = -1, val sent: Boolean = false) {
    val duration: Long get() = if (start >= 0 && last >= start) last - start else 0
    val due: Boolean get() = start >= 0 && duration > 60 * 60_000L && !sent
}
object SleepEpisode {
    const val MAX_GAP = 25 * 60_000L
    fun observe(old: Episode, now: Long, high: Boolean, interrupted: Boolean = false): Episode {
        if (!high || now < 0) return Episode()
        if (interrupted || old.start < 0 || old.last < old.start || now < old.last || now - old.last > MAX_GAP)
            return Episode(now, now)
        return old.copy(last = now)
    }
    fun durationText(ms: Long): String {
        val minutes = ms.coerceAtLeast(0) / 60_000L
        return "${minutes/60}h ${minutes%60}m"
    }
}
