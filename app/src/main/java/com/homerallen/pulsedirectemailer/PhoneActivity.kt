package com.homerallen.pulsedirectemailer

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import kotlinx.coroutines.ensureActive

data class PhoneActivitySignal(val recentUnlock: Boolean, val inactiveFor90Minutes: Boolean, val note: String, val lastActivityWall: Long = 0L, val interactiveUnlocked: Boolean = false)
object PhoneActivity {
    fun allowed(context: Context): Boolean = try {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) { false }
    // Usage access exposes coarse event timestamps, not typed text, touches or scroll contents.
    // Read only a short window immediately before an email. Never persist app identities.
    suspend fun observe(context:Context,guard:()->Boolean={true}):PhoneObservation {
        val start=System.currentTimeMillis()
        val monotonic=android.os.SystemClock.elapsedRealtime()
        if(!guard()||!allowed(context))return PhoneObservation(start,start)
        var latest=0L
        var unlocked=false
        return try {
            val usage=context.getSystemService(UsageStatsManager::class.java)
            val power=context.getSystemService(PowerManager::class.java)
            val lock=context.getSystemService(KeyguardManager::class.java)
            while(guard() && allowed(context)) {
                kotlinx.coroutines.currentCoroutineContext().let { it.ensureActive() }
                val now=System.currentTimeMillis()
                unlocked=power.isInteractive&&!lock.isDeviceLocked
                if(unlocked&&now>=start) {
                    val events=usage.queryEvents(start,now)
                    val event=UsageEvents.Event()
                    while(events.hasNextEvent()) {
                        events.getNextEvent(event)
                        if(event.eventType==UsageEvents.Event.USER_INTERACTION&&event.timeStamp in start..now)
                            latest=maxOf(latest,event.timeStamp)
                    }
                }
                val elapsed=android.os.SystemClock.elapsedRealtime()-monotonic
                if(elapsed>=PhoneObservationRules.WINDOW_MS) {
                    val clockValid=kotlin.math.abs((now-start)-elapsed)<=2000L
                    return PhoneObservation(start,now,latest,unlocked,clockValid&&guard()&&allowed(context))
                }
                kotlinx.coroutines.delay(minOf(PhoneObservationRules.SAMPLE_MS,PhoneObservationRules.WINDOW_MS-elapsed))
            }
            PhoneObservation(start,System.currentTimeMillis())
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){PhoneObservation(start,System.currentTimeMillis())}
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
            var lastForeground = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    UsageEvents.Event.KEYGUARD_HIDDEN -> lastUnlock = maxOf(lastUnlock, event.timeStamp)
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> lastScreenOff = maxOf(lastScreenOff, event.timeStamp)
                    UsageEvents.Event.SCREEN_INTERACTIVE -> lastScreenOn = maxOf(lastScreenOn, event.timeStamp)
                    UsageEvents.Event.ACTIVITY_RESUMED -> lastForeground = maxOf(lastForeground,event.timeStamp)
                }
            }
            val interactive = context.getSystemService(PowerManager::class.java).isInteractive
            val locked = context.getSystemService(KeyguardManager::class.java).isDeviceLocked
            val lastActivity = maxOf(lastUnlock,lastScreenOn,lastForeground)
            val recent = interactive && !locked && lastActivity > 0 && now-lastActivity in 0L..10L*60000L
            val inactive = !interactive && locked && lastScreenOff > lastScreenOn && now - lastScreenOff >= 90L * 60000L
            PhoneActivitySignal(recent, inactive, when {
                recent -> "Recent unlocked screen or foreground activity (proxy, not proof of typing or user presence)."
                interactive && !locked -> "Screen is interactive and unlocked; no recent interaction event established."
                inactive -> "Phone inactive and locked for at least 90 minutes."
                else -> "Phone activity does not establish current sleep/wake state."
            }, lastActivity, interactive && !locked)
        } catch (ex: Exception) {
            PhoneActivitySignal(false, false, "Phone activity unavailable: ${ex.javaClass.simpleName}.")
        }
    }
}
