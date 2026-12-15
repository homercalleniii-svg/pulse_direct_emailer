package com.homerallen.pulsedirectemailer

import android.content.Context
import android.os.SystemClock
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object SleepAlerts {
    private const val PREF = "pulse_sleep_alerts"
    private const val WORK = "pulse_sleep_observations"
    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("enabled", false)
    fun threshold(c: Context) = prefs(c).getInt("threshold", 85).coerceIn(80, 95)
    fun configure(c: Context, enabled: Boolean, threshold: Int) {
        val p = prefs(c)
        if (enabled != enabled(c) || threshold != threshold(c)) reset(c)
        p.edit().putBoolean("enabled", enabled).putInt("threshold", threshold.coerceIn(80,95)).apply()
        ensureWork(c)
    }
    fun ensureWork(c:Context) {
        val wm = WorkManager.getInstance(c)
        if (enabled(c) || PulseSchedule.enabled(c)) wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SleepAlertWorker>(15, TimeUnit.MINUTES).build())
        else { wm.cancelUniqueWork(WORK); WakeTracker.reset(c) }
    }
    @Synchronized fun reset(c: Context) {
        prefs(c).edit().remove("start").remove("last").remove("last_wall").remove("sent")
            .putLong("reset_at", System.currentTimeMillis()).apply()
    }
    @Synchronized fun record(c: Context, high: Boolean, interruptionWall: Long, queryStartedWall: Long): Episode {
        if (!enabled(c)) return Episode()
        val p = prefs(c)
        if (p.getLong("reset_at",0) >= queryStartedWall) return Episode()
        val now = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        val old = Episode(p.getLong("start",-1), p.getLong("last",-1), p.getBoolean("sent",false))
        val lastWall = p.getLong("last_wall",0)
        val discontinuity = old.last >= 0 && (lastWall <= 0 ||
            abs((wall-lastWall)-(now-old.last)) > 120_000L)
        val interruption = lastWall > 0 && interruptionWall > lastWall
        val next = SleepEpisode.observe(old, now, high, discontinuity || interruption)
        p.edit().putLong("start", next.start).putLong("last", next.last)
            .putLong("last_wall", wall).putBoolean("sent", next.sent).apply()
        return next
    }
    @Synchronized fun isCurrent(c: Context,episode: Episode): Boolean {
        val p = prefs(c)
        val lastWall = p.getLong("last_wall",0L)
        val phone = PhoneActivity.read(c)
        return enabled(c) && p.getLong("start",-1) == episode.start && !p.getBoolean("sent",false) &&
            SystemClock.elapsedRealtime()-episode.last in 0L..SleepEpisode.MAX_GAP && !phone.interactiveUnlocked && !phone.recentUnlock &&
            maxOf(phone.lastActivityWall,SleepSignal.lastInterruption(c)) <= lastWall
    }
    @Synchronized fun markSent(c: Context, episode: Episode) {
        val p = prefs(c)
        if (p.getLong("start",-1) == episode.start) p.edit().putBoolean("sent",true).apply()
    }
    fun status(c: Context): String {
        if (!enabled(c)) return "Sleep alerts off."
        val p = prefs(c)
        val e = Episode(p.getLong("start",-1),p.getLong("last",-1),p.getBoolean("sent",false))
        val gap = SystemClock.elapsedRealtime()-e.last
        return if (e.start < 0 || gap !in 0..SleepEpisode.MAX_GAP) "Waiting for sustained high-likelihood sleep."
        else "Observed high-likelihood span: ${SleepEpisode.durationText(e.duration)}" +
            if (e.sent) " (alert sent)." else " (alert not sent)."
    }
}
class SleepAlertWorker(c: Context, params: WorkerParameters): CoroutineWorker(c,params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        if (!SleepAlerts.enabled(c) && !PulseSchedule.enabled(c)) return Result.success()
        PulseSchedule.recover(c)
        val started = System.currentTimeMillis()
        Operations.stamp(c,"observation_start",started)
        val summary = MetricPoller.collect(c,guard={SleepAlerts.enabled(c)||PulseSchedule.enabled(c)})
        if (SleepAlerts.enabled(c) || PulseSchedule.enabled(c)) {
            WakeTracker.record(c,summary)
            Operations.stamp(c,"observation_complete")
        }
        if (!SleepAlerts.enabled(c)||SharingPause.paused(c)) return Result.success()
        val awake = summary.likelihood.awakePercent
        val high = awake != null && 100-awake >= SleepAlerts.threshold(c)
        val phone = PhoneActivity.read(c)
        val interruption = maxOf(phone.lastActivityWall, SleepSignal.lastInterruption(c))
        val episode = SleepAlerts.record(c, high && !phone.recentUnlock, interruption, started)
        if (episode.due && SleepAlerts.enabled(c)) {
            val cfg = MailPrefs.load(c)
            if (cfg.senderEmail.isNotBlank() && cfg.recipientEmail.isNotBlank() && cfg.appPassword.isNotBlank()) {
                val refreshed=MetricPoller.collect(c,initial=summary,guard={SleepAlerts.isCurrent(c,episode)})
                val refreshedAwake=refreshed.likelihood.awakePercent
                if(refreshedAwake!=null && 100-refreshedAwake>=SleepAlerts.threshold(c) && SleepAlerts.isCurrent(c,episode)) {
                    if (PulseEmailWorker.sendReport(c,refreshed,episode.duration, guard = { SleepAlerts.isCurrent(c,episode) })) SleepAlerts.markSent(c,episode)
                } else if(SleepAlerts.enabled(c)) {
                    SleepAlerts.record(c,false,maxOf(PhoneActivity.read(c).lastActivityWall,SleepSignal.lastInterruption(c)),started)
                }
            }
        }
        // An unavailable network does not stop observations. Retry alert only on a later qualifying observation.
        return Result.success()
    }
}
