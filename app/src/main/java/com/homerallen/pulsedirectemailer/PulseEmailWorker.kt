package com.homerallen.pulsedirectemailer
import android.content.Context
import androidx.work.*
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PulseEmailWorker(appContext: Context, workerParams: WorkerParameters) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val cfg = MailPrefs.load(applicationContext)
        if (cfg.senderEmail.isBlank() || cfg.appPassword.isBlank() || cfg.recipientEmail.isBlank()) {
            MailPrefs.setLastStatus(applicationContext, "Skipped: Fill in Sender Email, App Password, and Recipient Email.")
            return Result.success()
        }
        val summary = HealthSummaryReader.getHourlySummary(applicationContext)
        if (summary == null) {
            MailPrefs.setLastStatus(applicationContext, "Skipped: No pulse reading available.")
            return Result.success()
        }
        val signature = "${summary.avgBpm}|${summary.sleepState}|${summary.latestSampleIso}|${cfg.recipientEmail}"
        val forceSend = inputData.getBoolean(KEY_FORCE_SEND, false)
        if (!forceSend && signature == cfg.lastSentSignature) {
            MailPrefs.setLastStatus(applicationContext, "Skipped duplicate reading (${summary.avgBpm} BPM, ${summary.sleepState}).")
            return Result.success()
        }
        val nowStr = ZonedDateTime.now(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))
        val sampleNote = if (summary.sampleCount > 0) " across ${summary.sampleCount} readings" else ""
        val subject = "Pulse: ${summary.avgBpm} BPM (${summary.sleepState}; ${summary.readingType})"
        val body = "Pulse (${summary.readingType}): ${summary.avgBpm} BPM$sampleNote. Sleep state: ${summary.sleepState}. Latest sample: ${summary.latestSampleIso}. Sent at $nowStr via ${summary.source}."
        return try {
            withContext(Dispatchers.IO) {
                SmtpMailer.sendEmail(cfg.smtpHost, cfg.smtpPort, cfg.useSsl, cfg.senderEmail, cfg.appPassword, cfg.recipientEmail, subject, body)
            }
            MailPrefs.setLastSentSignature(applicationContext, signature)
            MailPrefs.setLastStatus(applicationContext, "Emailed ${summary.avgBpm} BPM (${summary.sleepState}) to ${cfg.recipientEmail} at $nowStr")
            Result.success()
        } catch (ex: kotlinx.coroutines.CancellationException) { throw ex }
          catch (ex: Exception) {
            MailPrefs.setLastStatus(applicationContext, "SMTP send failed (${ex.message}); will retry.")
            Result.retry()
        }
    }
    companion object {
        const val WORK_NAME = "pulse_direct_email_work"
        const val KEY_FORCE_SEND = "force_send"
        fun scheduleInterval(context: Context, intervalHours: Int) {
            val req = PeriodicWorkRequestBuilder<PulseEmailWorker>(intervalHours.coerceIn(1,24).toLong(), TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
