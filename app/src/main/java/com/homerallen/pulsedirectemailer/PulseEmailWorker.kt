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
        val pulse = if (summary?.readingType == "hourly average") "${summary.avgBpm} BPM" else "Unavailable"
        val state = summary?.sleepState ?: "unknown"
        val signature = "$pulse|$state|${summary?.latestSampleIso ?: "none"}|${cfg.recipientEmail}"
        val nowStr = ZonedDateTime.now(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))
        val sampleNote = if (summary?.readingType == "hourly average") " (${summary.sampleCount} readings)" else ""
        val subject = "Pulse Metric | $pulse | ${state.replaceFirstChar { it.uppercase() }}"
        val body = "Pulse (preceding 60 min average): $pulse$sampleNote. Sleep/wake state: $state. Sent at $nowStr. Unknown means no reliable synced state was available."
        return try {
            withContext(Dispatchers.IO) {
                SmtpMailer.sendEmail(cfg.smtpHost, cfg.smtpPort, cfg.useSsl, cfg.senderEmail, cfg.appPassword, cfg.recipientEmail, subject, body)
            }
            MailPrefs.setLastSentSignature(applicationContext, signature)
            MailPrefs.setLastStatus(applicationContext, "Emailed $pulse ($state) to ${cfg.recipientEmail} at $nowStr")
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
