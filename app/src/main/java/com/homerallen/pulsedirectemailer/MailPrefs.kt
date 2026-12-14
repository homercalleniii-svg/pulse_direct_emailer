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
    val lastSentSignature: String,
    val bccEmail: String = "",
    val ccEmail: String = ""
)

object MailPrefs {
    const val SMTP_HOST = "smtp.gmail.com"
    const val SMTP_PORT = 465
    const val SMTP_SSL = true
    private const val PREFS_NAME = "pulse_direct_mail_prefs"
    fun validConnection(sender: String, password: String, recipient: String, host: String, port: Int): Boolean = try {
        val from = javax.mail.internet.InternetAddress(sender.trim(), true)
        from.validate()
        !from.isGroup && RecipientRules.parseTo(recipient)!=null && password.isNotBlank() && host==SMTP_HOST && port==SMTP_PORT && password.replace(" ","").trim().length == 16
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
            smtpHost = SMTP_HOST,
            smtpPort = SMTP_PORT,
            useSsl = SMTP_SSL,
            deviceLabel = sp.getString("device_label", "Health Connect")?.takeUnless { it.isBlank() || it == "Garmin Watch" } ?: "Health Connect",
            intervalHours = 4,
            fallbackBpm = sp.getInt("fallback_bpm", 0),
            lastSentSignature = sp.getString("last_sent_sig", "") ?: "",
            bccEmail = sp.getString("bcc_email","") ?: "",
            ccEmail = sp.getString("cc_email","") ?: ""
        )
    }
    @Synchronized fun save(context: Context, senderEmail: String, appPassword: String, recipientEmail: String,
        smtpHost: String, smtpPort: Int, useSsl: Boolean, deviceLabel: String, intervalHours: Int, fallbackBpm: Int, bccEmail: String = "", ccEmail: String = "") {
        require(validConnection(senderEmail,appPassword,recipientEmail,SMTP_HOST,SMTP_PORT))
        val normalizedBcc=requireNotNull(RecipientRules.normalizedBcc(bccEmail)) { "Invalid BCC" }
        val normalizedCc=requireNotNull(RecipientRules.normalizedCc(ccEmail)) { "Invalid CC" }
        val normalizedTo=requireNotNull(RecipientRules.normalizedTo(recipientEmail)) { "Invalid To" }
        val sealed = CredentialVault.seal(appPassword.replace(" ", "").trim())
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("sender_email", senderEmail.trim())
            .putString("app_password_enc", sealed)
            .remove("app_password")
            .putString("recipient_email", normalizedTo)
            .putString("cc_email", normalizedCc)
            .putString("bcc_email", normalizedBcc)
            .remove("smtp_host").remove("smtp_port").remove("use_ssl")
            .putString("device_label", deviceLabel.trim().ifEmpty { "Health Connect" })
            .putInt("interval_hours", intervalHours.coerceIn(1, 24))
            .putInt("fallback_bpm", fallbackBpm.coerceAtLeast(0))
            .commit()
        check(stored) { "Could not persist settings" }
    }
    @Synchronized fun clearConfig(context:Context):Boolean {
        val p=context.getSharedPreferences(PREFS_NAME,Context.MODE_PRIVATE)
        return p.edit().clear().commit()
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
