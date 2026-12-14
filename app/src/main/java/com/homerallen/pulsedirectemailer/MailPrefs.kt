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
    fun validConnection(sender: String, password: String, recipient: String, host: String, port: Int): Boolean = try {
        val from = javax.mail.internet.InternetAddress(sender.trim(), true)
        from.validate()
        val to = javax.mail.internet.InternetAddress.parse(recipient.trim(),true)
        to.forEach { it.validate() }
        !from.isGroup && to.size == 1 && !to[0].isGroup && password.isNotBlank() && host.trim().matches(Regex("[A-Za-z0-9.-]+")) && port in 1..65535 &&
            (!host.trim().equals("smtp.gmail.com",true) || password.replace(" ","").trim().length == 16)
    } catch (_: Exception) { false }
    @Synchronized fun load(context: Context): MailConfig {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = sp.getString("app_password_enc", null)
        val password = if (encrypted != null) {
            try { CredentialVault.open(encrypted) } catch (_: Exception) { "" }
        } else {
            val legacy = sp.getString("app_password", "") ?: ""
            if (legacy.isNotEmpty()) {
                // Migrate only after encryption succeeds; never overwrite with plaintext.
                try { sp.edit().putString("app_password_enc", CredentialVault.seal(legacy)).remove("app_password").commit() }
                catch (_: Exception) { }
            }
            legacy
        }
        return MailConfig(
            senderEmail = sp.getString("sender_email", "") ?: "",
            appPassword = password,
            recipientEmail = sp.getString("recipient_email", "") ?: "",
            smtpHost = sp.getString("smtp_host", "smtp.gmail.com") ?: "smtp.gmail.com",
            smtpPort = sp.getInt("smtp_port", 465),
            useSsl = sp.getBoolean("use_ssl", true),
            deviceLabel = sp.getString("device_label", "Health Connect")?.takeUnless { it.isBlank() || it == "Garmin Watch" } ?: "Health Connect",
            intervalHours = 4,
            fallbackBpm = sp.getInt("fallback_bpm", 0),
            lastSentSignature = sp.getString("last_sent_sig", "") ?: ""
        )
    }
    @Synchronized fun save(context: Context, senderEmail: String, appPassword: String, recipientEmail: String,
        smtpHost: String, smtpPort: Int, useSsl: Boolean, deviceLabel: String, intervalHours: Int, fallbackBpm: Int) {
        require(validConnection(senderEmail,appPassword,recipientEmail,smtpHost,smtpPort))
        val sealed = CredentialVault.seal(appPassword.replace(" ", "").trim())
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("sender_email", senderEmail.trim())
            .putString("app_password_enc", sealed)
            .remove("app_password")
            .putString("recipient_email", recipientEmail.trim())
            .putString("smtp_host", smtpHost.trim().ifEmpty { "smtp.gmail.com" })
            .putInt("smtp_port", if (smtpPort in 1..65535) smtpPort else 465)
            .putBoolean("use_ssl", useSsl)
            .putString("device_label", deviceLabel.trim().ifEmpty { "Health Connect" })
            .putInt("interval_hours", intervalHours.coerceIn(1, 24))
            .putInt("fallback_bpm", fallbackBpm.coerceAtLeast(0))
            .commit()
        check(stored) { "Could not persist settings" }
    }
    fun labEmail(context:Context):Boolean = context.getSharedPreferences(PREFS_NAME,Context.MODE_PRIVATE).getBoolean("lab_email",false)
    fun setLabEmail(context:Context,enabled:Boolean) { context.getSharedPreferences(PREFS_NAME,Context.MODE_PRIVATE).edit().putBoolean("lab_email",enabled).apply() }
    fun setLastSentSignature(context: Context, sig: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString("last_sent_sig", sig).apply()
    }
    fun setLastStatus(context: Context, status: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString("last_status", status).apply()
    }
    fun getLastStatus(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString("last_status", "No email sent yet.") ?: "No email sent yet."
}
