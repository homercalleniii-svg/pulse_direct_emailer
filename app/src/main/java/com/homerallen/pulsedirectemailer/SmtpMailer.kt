package com.homerallen.pulsedirectemailer
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.SendFailedException
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

object SmtpMailer {
    internal fun properties()=Properties().apply {
        put("mail.smtp.host", MailPrefs.SMTP_HOST)
        put("mail.smtp.port", MailPrefs.SMTP_PORT.toString())
        put("mail.smtp.auth", "true")
        put("mail.smtp.connectiontimeout", "15000")
        put("mail.smtp.timeout", "15000")
        put("mail.smtp.writetimeout", "15000")
        put("mail.smtp.ssl.checkserveridentity", "true")
        put("mail.smtp.ssl.enable", "true")
        put("mail.smtp.sendpartial", "true")
    }
    internal fun message(session:Session,username:String,toAddress:String,subject:String,bodyText:String,ccEmail:String="")=message(session,username,requireNotNull(RecipientRules.plan(toAddress,ccEmail,"")),subject,bodyText)
    internal fun message(session:Session,username:String,plan:RecipientPlan,subject:String,bodyText:String)=MimeMessage(session).apply {
        setFrom(InternetAddress(username.trim()))
        setRecipients(Message.RecipientType.TO,plan.to.toTypedArray())
        if(plan.cc.isNotEmpty())setRecipients(Message.RecipientType.CC,plan.cc.toTypedArray())
        setSubject(subject,"UTF-8")
        setText(bodyText,"UTF-8")
    }
    fun sendEmail(username:String,appPassword:String,toAddress:String,subject:String,bodyText:String,bccEmail:String="",ccEmail:String=""):DeliveryResult {
        val plan=requireNotNull(RecipientRules.plan(toAddress,ccEmail,bccEmail))
        val envelope=plan.envelope
        val cleanPassword=appPassword.replace(" ","").trim()
        val session=Session.getInstance(properties(),object:Authenticator(){
            override fun getPasswordAuthentication()=PasswordAuthentication(username.trim(),cleanPassword)
        })
        val message=message(session,username,plan,subject,bodyText)
        return try {
            Transport.send(message,envelope)
            DeliveryRules.result(plan,envelope)
        } catch(e:SendFailedException){
            // Never retry the entire envelope after any confirmed acceptance.
            DeliveryRules.partial(plan,e).also{if(!it.anyAccepted)throw e}
        }
    }
}
