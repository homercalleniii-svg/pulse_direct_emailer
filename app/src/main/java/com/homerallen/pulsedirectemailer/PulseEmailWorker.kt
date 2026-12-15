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
            val privacyGeneration=SharingPause.generation(context)
            if (!guard() || !SharingPause.allowed(context,privacyGeneration)) return false
            val cfg = MailPrefs.load(context)
            if (!MailPrefs.validConnection(cfg.senderEmail,cfg.appPassword,cfg.recipientEmail,cfg.smtpHost,cfg.smtpPort) || RecipientRules.plan(cfg.recipientEmail,cfg.ccEmail,cfg.bccEmail)==null) {
                Operations.recordSend(context,kind,"Invalid credentials",false)
                MailPrefs.setLastStatus(context, "Skipped: Check sender, app password, To, CC and BCC addresses.")
                return false
            }
            val observation=PhoneActivity.observe(context,guard)
            if(!guard()||!SharingPause.allowed(context,privacyGeneration))return false
            // New interaction invalidates a pending sleep alert even if the screen relocks.
            if(sleepDurationMs!=null && observation.activeInteraction)return false
            val observedRaw=if(observation.strongWake)summary.copy(likelihood=PhoneObservationRules.apply(summary.likelihood,observation),sleepState="awake — phone interaction",stateObservedWall=observation.interactionWall,wakeEvidenceWall=if(kind=="Manual")0L else observation.interactionWall,diagnostic=summary.diagnostic+"\nPre-send: user interaction detected in 15s phone activity window.") else summary
            val now=java.time.Instant.now()
            val zone=java.time.ZoneId.systemDefault()
            val observed=observedRaw.copy(recovery=DailyRules.blend(observedRaw.recovery,DailyLog.checkIn(context),now.toEpochMilli()))
            val nowStr=now.atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))
            val pulse=observed.avgBpm?.let{"$it BPM"} ?: "Unavailable"
            val state=observed.likelihood.label()
            MetricHistory.logSummary(context,observed,"$kind report")
            val hud=EmailHud.render(observed,BuildInfo.VERSION,kind,now,zone,WakeTracker.label(context,observed),
                scheduledSlot,sleepDurationMs,false,DailyLog.weight(context,now.toEpochMilli(),zone),manualFields=DailyLog.manualFields(context))
            if(!hud.hasContent){
                Operations.recordSend(context,kind,"Skipped: no reportable fields",false)
                MailPrefs.setLastStatus(context,"Skipped: no reportable fields.")
                return false
            }
            return try {
                val delivery=withContext(Dispatchers.IO) {
                    if (!guard()||!SharingPause.allowed(context,privacyGeneration)) return@withContext null
                    SmtpMailer.sendEmail(cfg.senderEmail, cfg.appPassword, cfg.recipientEmail, hud.subject, hud.body, cfg.bccEmail, cfg.ccEmail)
                }?:return false
                Operations.recordSend(context,kind,delivery.label(),delivery.complete)
                MailPrefs.setLastStatus(context, "${delivery.label()} at $nowStr")
                // Partial acceptance is terminal for this attempt to avoid duplicate copies.
                delivery.anyAccepted
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) {
                Operations.recordSend(context,kind,"SMTP failed: ${ex.javaClass.simpleName}",false)
                MailPrefs.setLastStatus(context, "SMTP send failed: ${ex.javaClass.simpleName}.")
                false
            }
        }
    }
}
