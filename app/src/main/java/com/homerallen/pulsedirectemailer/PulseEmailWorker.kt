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
        val summary = HealthSummaryReader.getHourlySummary(applicationContext)
        return if (sendReport(applicationContext, summary)) Result.success() else Result.retry()
    }
    companion object {
        const val WORK_NAME = "pulse_direct_email_work"
        const val KEY_FORCE_SEND = "force_send"
        suspend fun sendReport(context: Context, summary: PulseSummary): Boolean {
            val cfg = MailPrefs.load(context)
            if (cfg.senderEmail.isBlank() || cfg.appPassword.isBlank() || cfg.recipientEmail.isBlank()) {
                MailPrefs.setLastStatus(context, "Skipped: Fill in Sender Email, App Password, and Recipient Email.")
                return true
            }
            val pulse = summary.avgBpm?.let { "$it BPM" } ?: "Unavailable"
            val state = summary.sleepState
            val nowStr = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))
            val sampleNote = if (summary.avgBpm != null) " (${summary.sampleCount} readings)" else ""
            val subject = "Pulse Metric | $pulse | ${state.replaceFirstChar { it.uppercase() }}"
            val body = "Pulse (preceding 60 min average): $pulse$sampleNote. Sleep/wake state: $state. Sent at $nowStr.\n\nData quality and state evidence:\n${summary.diagnostic}"
            return try {
                withContext(Dispatchers.IO) {
                    SmtpMailer.sendEmail(cfg.smtpHost, cfg.smtpPort, cfg.useSsl, cfg.senderEmail, cfg.appPassword, cfg.recipientEmail, subject, body)
                }
                MailPrefs.setLastStatus(context, "Emailed $pulse ($state) at $nowStr")
                true
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) {
                MailPrefs.setLastStatus(context, "SMTP send failed: ${ex.javaClass.simpleName}.")
                false
            }
        }
    }
}
