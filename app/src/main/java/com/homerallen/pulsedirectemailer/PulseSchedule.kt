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
    private const val EXTRA_GENERATION = "generation"
    private const val TAG = "pulse_fixed_slot"
    const val MAX_LATENESS_MS = ScheduleRules.MAX_LATENESS_MS
    fun isCurrent(c: Context,slot: Long,generation: Long): Boolean = !SharingPause.paused(c) && ScheduleRules.current(prefs(c).getBoolean("enabled",false),slot,generation,prefs(c).getLong("generation",0L),System.currentTimeMillis())
    private fun invalidate(c: Context) {
        val p = prefs(c)
        p.edit().putLong("generation",p.getLong("generation",0L)+1).apply()
        WorkManager.getInstance(c).cancelAllWorkByTag(TAG)
    }
    fun enabled(c:Context) = prefs(c).getBoolean("enabled",false)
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
    private fun intent(context: Context, slot: Long = 0L, generation: Long = -1L) =
        PendingIntent.getBroadcast(context, 401, Intent(context, PulseScheduleReceiver::class.java)
            .setAction(ACTION).putExtra(EXTRA_SLOT, slot).putExtra(EXTRA_GENERATION,generation),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun exactAllowed(c:Context):Boolean = android.os.Build.VERSION.SDK_INT < 31 || alarm(c).canScheduleExactAlarms()
    @Synchronized fun refreshAfterPrivacyChange(context:Context){
        invalidate(context)
        alarm(context).cancel(intent(context))
        prefs(context).edit().remove("registered_slot").remove("registered_exact").apply()
        Operations.stamp(context,"next_alarm",0)
        if(enabled(context))scheduleNext(context)
    }
    @Synchronized fun enable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PulseEmailWorker.WORK_NAME)
        invalidate(context)
        prefs(context).edit().putBoolean("enabled", true).apply()
        scheduleNext(context)
    }
    @Synchronized fun disable(context: Context) {
        prefs(context).edit().putBoolean("enabled", false).apply()
        ManualGarminBriefing.cancel(context)
        invalidate(context)
        alarm(context).cancel(intent(context))
        prefs(context).edit().remove("registered_slot").remove("registered_exact").apply()
        Operations.stamp(context,"next_alarm",0)
        Operations.note(context,"alarm_result","Cancelled")
        WorkManager.getInstance(context).cancelUniqueWork(PulseEmailWorker.WORK_NAME)
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
    }
    @Synchronized fun scheduleNext(context: Context) {
        if (!prefs(context).getBoolean("enabled", false) || SharingPause.paused(context)) return
        val now = ZonedDateTime.now()
        val times = parseTimes(timesText(context)) ?: parseTimes(DEFAULT_TIMES)!!
        val next = ScheduleRules.next(now,times) ?: return
        register(context,next.toInstant().toEpochMilli())
    }
    private fun register(context:Context,slot:Long) {
        val p=prefs(context)
        val pi=intent(context,slot,p.getLong("generation",0L))
        var exact=exactAllowed(context)
        try {
            if(exact) {
                try { alarm(context).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,slot,pi) }
                catch(_:SecurityException) { exact=false; alarm(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,slot,pi) }
            } else alarm(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,slot,pi)
            p.edit().putLong("registered_slot",slot).putBoolean("registered_exact",exact).apply()
            Operations.stamp(context,"next_alarm",slot)
            Operations.note(context,"alarm_result",if(exact) "Registered (exact alarm)" else "Registered (inexact alarm)")
        } catch(e:Exception) {
            p.edit().remove("registered_slot").apply()
            Operations.stamp(context,"next_alarm",0)
            Operations.note(context,"alarm_result","Registration failed: ${e.javaClass.simpleName}")
        }
    }
    private fun enqueueSlot(context:Context,slot:Long,generation:Long) {
        val p=prefs(context)
        if(!isCurrent(context,slot,generation) || p.getLong("registered_slot",0)!=slot) return
        val request=OneTimeWorkRequestBuilder<PulseEmailWorker>().addTag(TAG)
            .setInputData(workDataOf("slot" to slot,"generation" to generation))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork("pulse_slot_${generation}_$slot",ExistingWorkPolicy.KEEP,request)
        p.edit().remove("registered_slot").apply()
    }
    @Synchronized fun recover(context:Context,rearm:Boolean=false) {
        if(SharingPause.paused(context))return
        val p=prefs(context)
        val slot=p.getLong("registered_slot",0)
        val changed=rearm || p.getBoolean("registered_exact",false)!=exactAllowed(context)
        when(AlarmRecoveryRules.decide(enabled(context),slot,System.currentTimeMillis(),changed)) {
            AlarmRecoveryRules.Action.NONE -> Unit
            AlarmRecoveryRules.Action.ARM_NEXT -> scheduleNext(context)
            AlarmRecoveryRules.Action.REARM_EXISTING -> register(context,slot)
            AlarmRecoveryRules.Action.RECOVER_DUE -> {
                Operations.stamp(context,"watchdog_recovery")
                enqueueSlot(context,slot,p.getLong("generation",0L))
                scheduleNext(context)
            }
        }
    }
    @Synchronized fun onReceive(context: Context, received: Intent) {
        if(!ProductRules.allowedBroadcast(received.action))return
        if (received.action == Intent.ACTION_BOOT_COMPLETED || received.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            SleepSignal.restore(context)
            SleepAlerts.ensureWork(context)
        }
        if (received.action == Intent.ACTION_BOOT_COMPLETED || received.action == Intent.ACTION_TIME_CHANGED || received.action == Intent.ACTION_TIMEZONE_CHANGED) {
            SleepAlerts.reset(context)
            WakeTracker.reset(context)
            invalidate(context)
        }
        if (!prefs(context).getBoolean("enabled", false)) return
        if (received.action == ACTION) {
            Operations.stamp(context,"alarm_callback")
            val slot = received.getLongExtra(EXTRA_SLOT, 0L)
            val generation = received.getLongExtra(EXTRA_GENERATION,-1L)
            // Reject stale callbacks rather than displacing the next registered alarm.
            if(prefs(context).getLong("registered_slot",0)!=slot || generation!=prefs(context).getLong("generation",0L)) return
            enqueueSlot(context,slot,generation)
        }
        if(received.action == "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED") { recover(context,true); return }
        scheduleNext(context)
    }
}
class PulseScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action=intent.action
        if(!ProductRules.allowedBroadcast(action))return
        PulseSchedule.onReceive(context,intent)
    }
}
