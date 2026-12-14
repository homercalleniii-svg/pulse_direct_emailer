package com.homerallen.pulsedirectemailer

import android.content.Context

data class MailConfig(
    val senderEmail: String,
    val appPassword: String,
    val recipientEmail: String,
    val smtpHost: String,
    val smtpPort: Int,
    val useSsl: Boolean,
    val deviceLabel: String,
    val intervalHours: Int,
    val fallbackBpm: Int,
    val lastSentSignature: String
)

object MailPrefs {
    private const val PREFS_NAME = "pulse_direct_mail_prefs"
    fun load(context: Context): MailConfig {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return MailConfig(
            senderEmail = sp.getString("sender_email", "") ?: "",
            appPassword = sp.getString("app_password", "") ?: "",
            recipientEmail = sp.getString("recipient_email", "") ?: "",
            smtpHost = sp.getString("smtp_host", "smtp.gmail.com") ?: "smtp.gmail.com",
            smtpPort = sp.getInt("smtp_port", 465),
            useSsl = sp.getBoolean("use_ssl", true),
            deviceLabel = sp.getString("device_label", "Garmin Watch") ?: "Garmin Watch",
            intervalHours = sp.getInt("interval_hours", 1).coerceIn(1, 24),
            fallbackBpm = sp.getInt("fallback_bpm", 0),
            lastSentSignature = sp.getString("last_sent_sig", "") ?: ""
        )
    }
    fun save(context: Context, senderEmail: String, appPassword: String, recipientEmail: String,
        smtpHost: String, smtpPort: Int, useSsl: Boolean, deviceLabel: String, intervalHours: Int, fallbackBpm: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("sender_email", senderEmail.trim())
            .putString("app_password", appPassword.replace(" ", "").trim())
            .putString("recipient_email", recipientEmail.trim())
            .putString("smtp_host", smtpHost.trim().ifEmpty { "smtp.gmail.com" })
            .putInt("smtp_port", if (smtpPort in 1..65535) smtpPort else 465)
            .putBoolean("use_ssl", useSsl)
            .putString("device_label", deviceLabel.trim().ifEmpty { "Garmin Watch" })
            .putInt("interval_hours", intervalHours.coerceIn(1, 24))
            .putInt("fallback_bpm", fallbackBpm.coerceAtLeast(0))
            .apply()
    }
    fun setLastSentSignature(context: Context, sig: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString("last_sent_sig", sig).apply()
    }
    fun setLastStatus(context: Context, status: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString("last_status", status).apply()
    }
    fun getLastStatus(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString("last_status", "No email sent yet.") ?: "No email sent yet."
}
