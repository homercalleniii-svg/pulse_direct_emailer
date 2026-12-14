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
            if (!MailPrefs.validConnection(cfg.senderEmail,cfg.appPassword,cfg.recipientEmail,cfg.smtpHost,cfg.smtpPort)) {
                Operations.recordSend(context,kind,"Invalid credentials",false)
                MailPrefs.setLastStatus(context, "Skipped: Fill in Sender Email, App Password, and Recipient Email.")
                return false
            }
            val pulse = summary.avgBpm?.let { "$it BPM" } ?: "Unavailable"
            val state = summary.likelihood.label()
            val oxygen = summary.avgSpo2?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "N/A"
            val nowStr = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))
            val sampleNote = if (summary.avgBpm != null) " (${summary.sampleCount} readings)" else ""
            val duration = sleepDurationMs?.let { SleepEpisode.durationText(it) }
            val wakeStatus = WakeTracker.label(context,summary)
            val subject = "$pulse${summary.pulseCoverage?.qualifier.orEmpty()}, SpO₂ $oxygen, $state" + (if(wakeStatus.startsWith("Sustained wake (est.)")) " | $wakeStatus" else "") + (duration?.let { " | Sleep alert: $it so far (est.)" } ?: "")
            val timing = scheduledSlot?.let { " | Scheduled for ${java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))}" }.orEmpty()
            val body = "Pulse Direct Emailer • Development build ${BuildInfo.VERSION}\nTransmission: $kind$timing\n\nPulse (preceding 60 min average): $pulse$sampleNote. SpO₂ (preceding 60 min average): $oxygen (${summary.spo2Count} readings). Sleep/wake: $state. Sent at $nowStr. Percent is a heuristic score, not a calibrated probability.\n$wakeStatus. Sustained wake requires repeated qualifying observations over at least 30 minutes; not proof of continuous wake.\n\nData quality and state evidence:\n${summary.diagnostic}" + (duration?.let { "\n\nSleep alert: $it elapsed between consecutive qualifying observations. This is not confirmed continuous sleep or actual sleep onset." } ?: "")
            return try {
                withContext(Dispatchers.IO) {
                    if (!guard()) return@withContext false
                    SmtpMailer.sendEmail(cfg.smtpHost, cfg.smtpPort, cfg.useSsl, cfg.senderEmail, cfg.appPassword, cfg.recipientEmail, subject, body)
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
