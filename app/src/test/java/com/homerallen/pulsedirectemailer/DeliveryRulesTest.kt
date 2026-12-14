package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import javax.mail.Address
import javax.mail.SendFailedException
import javax.mail.internet.InternetAddress
import javax.mail.Message
import javax.mail.Session
import java.io.ByteArrayOutputStream
import java.util.Properties
class DeliveryRulesTest {
    private val env=RecipientRules.envelope("to@example.com","blind@example.org, other@example.net")
    @Test fun complete(){val r=DeliveryRules.result(env,env);assertTrue(r.complete);assertTrue(r.anyAccepted);assertEquals(2,r.bccAccepted)}
    @Test fun rejectedBccDoesNotErasePrimary(){val r=DeliveryRules.result(env,arrayOf(env[0],env[1]));assertTrue(r.primaryAccepted);assertTrue(r.anyAccepted);assertFalse(r.complete);assertEquals(1,r.bccAccepted)}
    @Test fun onlyBccAccepted(){val r=DeliveryRules.result(env,arrayOf(env[1]));assertFalse(r.primaryAccepted);assertTrue(r.anyAccepted);assertFalse(r.complete)}
    @Test fun noneAccepted(){assertFalse(DeliveryRules.result(env,emptyArray<Address>()).anyAccepted)}
    @Test fun duplicateAcceptedNotCountedTwice(){assertEquals(1,DeliveryRules.result(env,arrayOf(env[1],env[1])).bccAccepted)}
    @Test fun caseInsensitive(){assertTrue(DeliveryRules.result(env,arrayOf(InternetAddress("TO@example.com"))).primaryAccepted)}
    @Test fun unknownAcceptedIgnored(){assertFalse(DeliveryRules.result(env,arrayOf(InternetAddress("unrelated@example.com"))).anyAccepted)}
    @Test fun partialExceptionUsesSentNotUnsent(){val e=SendFailedException("partial",null,arrayOf<Address>(env[0]),arrayOf<Address>(env[1]),arrayOf<Address>(env[2]));val r=DeliveryRules.partial(env,e);assertTrue(r.primaryAccepted);assertEquals(0,r.bccAccepted)}
    @Test fun exceptionWithNoSentAddresses(){assertFalse(DeliveryRules.partial(env,SendFailedException("failed")).anyAccepted)}
    @Test fun noBcc(){val a=RecipientRules.envelope("to@example.com","");assertTrue(DeliveryRules.result(a,a).complete)}
    @Test fun duplicatePrimaryNotExpectedBcc(){val a=RecipientRules.envelope("to@example.com","TO@example.com");assertEquals(0,DeliveryRules.result(a,a).bccExpected)}
    @Test fun labelsDoNotLeakAddresses(){val label=DeliveryRules.result(env,arrayOf(env[0])).label();assertEquals("SMTP partial delivery: TO 1/1; CC 0/0; BCC 0/2 accepted",label);assertFalse(label.contains("@"))}
    @Test fun mimeDoesNotExposeBlindCopies(){val m=SmtpMailer.message(Session.getInstance(Properties()),"sender@example.com","to@example.com","1 pulse","Status: Testing");m.saveChanges();val out=ByteArrayOutputStream();m.writeTo(out);val wire=out.toString("UTF-8");assertNull(m.getRecipients(Message.RecipientType.BCC));assertFalse(wire.contains("blind@example.org"));assertTrue(wire.contains("To: to@example.com"))}
    @Test fun partialDeliveryEnabled(){assertEquals("true",SmtpMailer.properties().getProperty("mail.smtp.sendpartial"))}
}
