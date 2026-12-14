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
    private val hours = listOf(2, 6, 10, 14, 18, 22)
    private fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private fun alarm(context: Context) = context.getSystemService(AlarmManager::class.java)
    private fun intent(context: Context, slot: Long = 0L) =
        PendingIntent.getBroadcast(context, 401, Intent(context, PulseScheduleReceiver::class.java)
            .setAction(ACTION).putExtra(EXTRA_SLOT, slot),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun enable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PulseEmailWorker.WORK_NAME)
        prefs(context).edit().putBoolean("enabled", true).apply()
        scheduleNext(context)
    }
    fun disable(context: Context) {
        prefs(context).edit().putBoolean("enabled", false).apply()
        alarm(context).cancel(intent(context))
        WorkManager.getInstance(context).cancelUniqueWork(PulseEmailWorker.WORK_NAME)
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
    }
    fun scheduleNext(context: Context) {
        if (!prefs(context).getBoolean("enabled", false)) return
        val now = ZonedDateTime.now()
        val next = (0L..1L).flatMap { offset ->
            hours.map { h -> now.toLocalDate().plusDays(offset).atTime(h, 1).atZone(now.zone) }
        }.first { it.isAfter(now) }
        val slot = next.toInstant().toEpochMilli()
        alarm(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, slot, intent(context, slot))
    }
    fun onReceive(context: Context, received: Intent) {
        if (received.action == Intent.ACTION_BOOT_COMPLETED || received.action == Intent.ACTION_MY_PACKAGE_REPLACED) SleepSignal.restore(context)
        if (!prefs(context).getBoolean("enabled", false)) return
        if (received.action == ACTION) {
            val slot = received.getLongExtra(EXTRA_SLOT, 0L)
            if (slot > 0L) {
                val request = OneTimeWorkRequestBuilder<PulseEmailWorker>()
                    .addTag(TAG)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork("pulse_slot_$slot", ExistingWorkPolicy.KEEP, request)
            }
        }
        scheduleNext(context)
    }
}
class PulseScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = PulseSchedule.onReceive(context, intent)
}
