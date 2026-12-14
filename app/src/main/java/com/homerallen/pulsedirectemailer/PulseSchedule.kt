package com.homerallen.pulsedirectemailer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.*
import java.time.ZonedDateTime

object PulseSchedule {
    private const val PREF = "pulse_fixed_schedule"
    private const val ACTION = "com.homerallen.pulsedirectemailer.SEND_SLOT"
    private const val EXTRA_SLOT = "slot"
    private const val TAG = "pulse_fixed_slot"
    const val MAX_LATENESS_MS = 60*60_000L
    fun isCurrent(c: Context,slot: Long,generation: Long): Boolean = prefs(c).getBoolean("enabled",false) &&
        generation == prefs(c).getLong("generation",0L) && slot > 0L && System.currentTimeMillis()-slot in 0L..MAX_LATENESS_MS
    private fun invalidate(c: Context) {
        val p = prefs(c)
        p.edit().putLong("generation",p.getLong("generation",0L)+1).apply()
        WorkManager.getInstance(c).cancelAllWorkByTag(TAG)
    }
    const val DEFAULT_TIMES = "02:01, 06:01, 10:01, 14:01, 18:01, 22:01"
    fun parseTimes(raw: String): List<java.time.LocalTime>? {
        val pieces = raw.split(Regex("[,;\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }
        if (pieces.isEmpty() || pieces.size > 24 || pieces.any { !it.matches(Regex("(?:[01]?[0-9]|2[0-3]):[0-5][0-9]")) }) return null
        return pieces.map { java.time.LocalTime.of(it.substringBefore(":").toInt(),it.substringAfter(":").toInt()) }.distinct().sorted()
    }
    fun timesText(c: Context) = prefs(c).getString("times",DEFAULT_TIMES) ?: DEFAULT_TIMES
    fun setTimes(c: Context, times: List<java.time.LocalTime>) {
        prefs(c).edit().putString("times",times.joinToString(", ")).apply()
    }
    private fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private fun alarm(context: Context) = context.getSystemService(AlarmManager::class.java)
    private fun intent(context: Context, slot: Long = 0L) =
        PendingIntent.getBroadcast(context, 401, Intent(context, PulseScheduleReceiver::class.java)
            .setAction(ACTION).putExtra(EXTRA_SLOT, slot),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun enable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PulseEmailWorker.WORK_NAME)
        invalidate(context)
        prefs(context).edit().putBoolean("enabled", true).apply()
        scheduleNext(context)
    }
    fun disable(context: Context) {
        prefs(context).edit().putBoolean("enabled", false).apply()
        invalidate(context)
        alarm(context).cancel(intent(context))
        WorkManager.getInstance(context).cancelUniqueWork(PulseEmailWorker.WORK_NAME)
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
    }
    fun scheduleNext(context: Context) {
        if (!prefs(context).getBoolean("enabled", false)) return
        val now = ZonedDateTime.now()
        val times = parseTimes(timesText(context)) ?: parseTimes(DEFAULT_TIMES)!!
        val next = (0L..1L).flatMap { offset ->
            times.map { t -> now.toLocalDate().plusDays(offset).atTime(t).atZone(now.zone) }
        }.filter { it.isAfter(now) }.minByOrNull { it.toInstant() } ?: return
        val slot = next.toInstant().toEpochMilli()
        alarm(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, slot, intent(context, slot))
    }
    fun onReceive(context: Context, received: Intent) {
        if (received.action == Intent.ACTION_BOOT_COMPLETED || received.action == Intent.ACTION_MY_PACKAGE_REPLACED) SleepSignal.restore(context)
        if (received.action == Intent.ACTION_BOOT_COMPLETED || received.action == Intent.ACTION_TIME_CHANGED || received.action == Intent.ACTION_TIMEZONE_CHANGED) {
            SleepAlerts.reset(context)
            invalidate(context)
        }
        if (!prefs(context).getBoolean("enabled", false)) return
        if (received.action == ACTION) {
            val slot = received.getLongExtra(EXTRA_SLOT, 0L)
            val generation = prefs(context).getLong("generation",0L)
            if (isCurrent(context,slot,generation)) {
                val request = OneTimeWorkRequestBuilder<PulseEmailWorker>()
                    .addTag(TAG)
                    .setInputData(workDataOf("slot" to slot, "generation" to generation))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork("pulse_slot_${generation}_$slot", ExistingWorkPolicy.KEEP, request)
            }
        }
        scheduleNext(context)
    }
}
class PulseScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = PulseSchedule.onReceive(context, intent)
}
