package com.homerallen.pulsedirectemailer

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process

data class PhoneActivitySignal(val recentUnlock: Boolean, val inactiveFor90Minutes: Boolean, val note: String, val lastActivityWall: Long = 0L)
object PhoneActivity {
    fun allowed(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }
    fun read(context: Context): PhoneActivitySignal {
        if (Build.VERSION.SDK_INT < 28 || !allowed(context))
            return PhoneActivitySignal(false, false, "Optional phone activity access not enabled.")
        return try {
            val now = System.currentTimeMillis()
            val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(now - 24L * 3600000L, now)
            val event = UsageEvents.Event()
            var lastUnlock = 0L
            var lastScreenOff = 0L
            var lastScreenOn = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    UsageEvents.Event.KEYGUARD_HIDDEN -> lastUnlock = maxOf(lastUnlock, event.timeStamp)
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> lastScreenOff = maxOf(lastScreenOff, event.timeStamp)
                    UsageEvents.Event.SCREEN_INTERACTIVE -> lastScreenOn = maxOf(lastScreenOn, event.timeStamp)
                }
            }
            val interactive = context.getSystemService(PowerManager::class.java).isInteractive
            val locked = context.getSystemService(KeyguardManager::class.java).isDeviceLocked
            val recent = interactive && !locked && lastUnlock > 0 && now - lastUnlock <= 10L * 60000L
            val inactive = !interactive && locked && lastScreenOff > lastScreenOn && now - lastScreenOff >= 90L * 60000L
            PhoneActivitySignal(recent, inactive, when {
                recent -> "Recent unlocked phone interaction detected (proxy, not a physiological measurement)."
                inactive -> "Phone inactive and locked for at least 90 minutes."
                else -> "Phone activity does not establish current sleep/wake state."
            }, maxOf(lastUnlock,lastScreenOn))
        } catch (ex: Exception) {
            PhoneActivitySignal(false, false, "Phone activity unavailable: ${ex.javaClass.simpleName}.")
        }
    }
}
