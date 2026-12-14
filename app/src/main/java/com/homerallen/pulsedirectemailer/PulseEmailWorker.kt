package com.homerallen.pulsedirectemailer

import android.content.Context
import androidx.work.*
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PulseEmailWorker(appContext: Context, workerParams: WorkerParameters) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val slot = inputData.getLong("slot",0L)
        val generation = inputData.getLong("generation",-1L)
        if (!PulseSchedule.isCurrent(c,slot,generation)) return Result.success()
        Operations.stamp(c,"scheduled_start")
        val summary = MetricPoller.collect(c, guard={ PulseSchedule.isCurrent(c,slot,generation) })
        if (!PulseSchedule.isCurrent(c,slot,generation)) return Result.success()
        return if (sendReport(c,summary, kind = "Scheduled", scheduledSlot = slot, guard = { PulseSchedule.isCurrent(c,slot,generation) })) Result.success()
            else if (runAttemptCount < 3 && PulseSchedule.isCurrent(c,slot,generation)) Result.retry() else Result.failure()
    }
    companion object {
        const val WORK_NAME = "pulse_direct_email_work"
        const val KEY_FORCE_SEND = "force_send"
        suspend fun sendReport(context: Context, summary: PulseSummary, sleepDurationMs: Long? = null, kind: String = if(sleepDurationMs!=null) "Sleep alert" else "Manual", scheduledSlot: Long? = null, guard: () -> Boolean = { true }): Boolean {
            if (!guard()) return false
            val cfg = MailPrefs.load(context)
            if (!MailPrefs.validConnection(cfg.senderEmail,cfg.appPassword,cfg.recipientEmail,cfg.smtpHost,cfg.smtpPort) || RecipientRules.parseBcc(cfg.bccEmail)==null) {
                Operations.recordSend(context,kind,"Invalid credentials",false)
                MailPrefs.setLastStatus(context, "Skipped: Check sender, app password, recipient and optional BCC.")
                return false
            }
            val now=java.time.Instant.now()
            val zone=java.time.ZoneId.systemDefault()
            val nowStr=now.atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))
            val pulse=summary.avgBpm?.let{"$it BPM"} ?: "Unavailable"
            val state=summary.likelihood.label()
            MetricHistory.logSummary(context,summary,"$kind report")
            val hud=EmailHud.render(summary,BuildInfo.VERSION,kind,now,zone,WakeTracker.label(context,summary),
                scheduledSlot,sleepDurationMs,false)
            return try {
                withContext(Dispatchers.IO) {
                    if (!guard()) return@withContext false
                    SmtpMailer.sendEmail(cfg.senderEmail, cfg.appPassword, cfg.recipientEmail, hud.subject, hud.body, cfg.bccEmail)
                    true
                }.also { if (!it) return false }
                Operations.recordSend(context,kind,"SMTP accepted",true)
                MailPrefs.setLastStatus(context, "Emailed $pulse ($state) at $nowStr")
                true
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) {
                Operations.recordSend(context,kind,"SMTP failed: ${ex.javaClass.simpleName}",false)
                MailPrefs.setLastStatus(context, "SMTP send failed: ${ex.javaClass.simpleName}.")
                false
            }
        }
    }
}
