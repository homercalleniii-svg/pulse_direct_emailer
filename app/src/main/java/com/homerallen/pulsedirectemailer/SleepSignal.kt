package com.homerallen.pulsedirectemailer

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.SleepClassifyEvent
import com.google.android.gms.location.SleepSegmentRequest

data class SleepSignalReading(val high: Boolean, val low: Boolean, val note: String, val motion: Boolean = false)
object SleepSignal {
    private const val PREF = "optional_sleep_classifier"
    private const val ACTION = "com.homerallen.pulsedirectemailer.SLEEP_CLASSIFIER"
    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun allowed(c: Context) = Build.VERSION.SDK_INT < 29 ||
        c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    private fun pending(c: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(c, 902, Intent(c, SleepSignalReceiver::class.java).setAction(ACTION), flags)
    }
    fun enable(c: Context, result: (Boolean) -> Unit = {}) {
        if (!allowed(c)) { result(false); return }
        prefs(c).edit().putBoolean("enabled", true).apply()
        try {
            ActivityRecognition.getClient(c).requestSleepSegmentUpdates(pending(c), SleepSegmentRequest.getDefaultSleepSegmentRequest())
                .addOnSuccessListener { result(true) }
                .addOnFailureListener { prefs(c).edit().putBoolean("enabled", false).apply(); result(false) }
        } catch(_:SecurityException){prefs(c).edit().putBoolean("enabled",false).apply();result(false)}
    }
    fun disable(c: Context) {
        prefs(c).edit().clear().apply()
        try { ActivityRecognition.getClient(c).removeSleepSegmentUpdates(pending(c)) } catch(_:SecurityException) { /* Permission revoked: local classifier already disabled. */ }
    }
    fun restore(c: Context) {
        if (allowed(c) && prefs(c).getBoolean("enabled", false)) enable(c)
    }
    fun receive(c: Context, i: Intent) {
        if (i.action != ACTION || !allowed(c) || !prefs(c).getBoolean("enabled", false)) return
        if (!SleepClassifyEvent.hasEvents(i)) return
        val events = SleepClassifyEvent.extractEvents(i).sortedBy { it.timestampMillis }
        val now = System.currentTimeMillis()
        val p = prefs(c)
        for (event in events) {
            val time = event.timestampMillis
            if (time > now || time <= p.getLong("time", 0L)) continue
            if (event.confidence < 85 || event.motion > 0) p.edit().putLong("interrupt",time).apply()
            p.edit().putLong("previous_time", p.getLong("time", 0L))
                .putInt("previous_confidence", p.getInt("confidence", -1))
                .putLong("time", time).putInt("confidence", event.confidence)
                .putInt("motion", event.motion).apply()
        }
    }
    fun lastInterruption(c: Context): Long = if (allowed(c) && prefs(c).getBoolean("enabled", false)) prefs(c).getLong("interrupt",0L) else 0L
    fun read(c: Context): SleepSignalReading {
        if (!allowed(c) || !prefs(c).getBoolean("enabled", false))
            return SleepSignalReading(false, false, "Optional Android sleep classifier disabled.")
        val p = prefs(c)
        val now = System.currentTimeMillis()
        val t = p.getLong("time", 0L)
        val previous = p.getLong("previous_time", 0L)
        val score = p.getInt("confidence", -1)
        val prior = p.getInt("previous_confidence", -1)
        if (t <= 0 || now - t !in 0L..20L*60000L)
            return SleepSignalReading(false, false, "Android sleep classification not yet available or stale.")
        val consecutive = previous > 0 && t - previous in 1L..20L*60000L
        return SleepSignalReading(consecutive && score >= 85 && prior >= 85,
            consecutive && score in 0..20 && prior in 0..20,
            "Android sleep classifier: $score/100, age ${(now-t)/60000} min; previous score ${if (prior < 0) "not yet available" else prior.toString()}. Classifier score is not a validated personal probability. Motion indicator: ${p.getInt("motion", -1)}.",
            motion = p.getInt("motion", -1) > 0)
    }
}
class SleepSignalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = SleepSignal.receive(context, intent)
}
