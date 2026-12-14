package com.homerallen.pulsedirectemailer
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

object SmtpMailer {
    fun sendEmail(username: String,
        appPassword: String, toAddress: String, subject: String, bodyText: String, bccEmail: String = "") {
        val envelope=RecipientRules.envelope(toAddress,bccEmail)
        val cleanPassword = appPassword.replace(" ", "").trim()
        val props = Properties().apply {
            put("mail.smtp.host", MailPrefs.SMTP_HOST)
            put("mail.smtp.port", MailPrefs.SMTP_PORT.toString())
            put("mail.smtp.auth", "true")
            put("mail.smtp.connectiontimeout", "15000")
            put("mail.smtp.timeout", "15000")
            put("mail.smtp.writetimeout", "15000")
            put("mail.smtp.ssl.checkserveridentity", "true")
            put("mail.smtp.ssl.enable", "true")
        }
        val session = Session.getInstance(props, object : Authenticator() {
            override fun getPasswordAuthentication() = PasswordAuthentication(username.trim(), cleanPassword)
        })
        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(username.trim()))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(toAddress.trim()))
            setSubject(subject, "UTF-8")
            setText(bodyText, "UTF-8")
        }
        // Explicit envelope delivers blind copies without adding any BCC header.
        Transport.send(message,envelope)
    }
}
