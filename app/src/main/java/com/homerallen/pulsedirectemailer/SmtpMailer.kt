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
    fun sendEmail(host: String, port: Int, useSsl: Boolean, username: String,
        appPassword: String, toAddress: String, subject: String, bodyText: String) {
        val cleanPassword = appPassword.replace(" ", "").trim()
        val props = Properties().apply {
            put("mail.smtp.host", host.trim())
            put("mail.smtp.port", port.toString())
            put("mail.smtp.auth", "true")
            put("mail.smtp.connectiontimeout", "15000")
            put("mail.smtp.timeout", "15000")
            put("mail.smtp.writetimeout", "15000")
            put("mail.smtp.ssl.checkserveridentity", "true")
            if (useSsl || port == 465) {
                put("mail.smtp.ssl.enable", "true")
            } else {
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.starttls.required", "true")
            }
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
        Transport.send(message)
    }
}
