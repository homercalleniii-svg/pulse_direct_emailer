package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
import javax.mail.Message
import javax.mail.Address
import javax.mail.SendFailedException
import javax.mail.Session
import java.util.Properties
import java.io.ByteArrayOutputStream
class MultiRecipientTest {
    private val plan=RecipientRules.plan("a@example.com,b@example.com","c@example.com;d@example.com","e@example.com,f@example.com")!!
    @Test fun multipleTo(){assertEquals(2,plan.to.size)}
    @Test fun multipleCc(){assertEquals(2,plan.cc.size)}
    @Test fun multipleBcc(){assertEquals(2,plan.bcc.size)}
    @Test fun envelopeAll(){assertEquals(listOf("a","b","c","d","e","f"),plan.envelope.map{it.address.substringBefore("@")})}
    @Test fun requiredTo(){assertNull(RecipientRules.plan("","c@example.com",""))}
    @Test fun optionalLists(){assertNotNull(RecipientRules.plan("a@example.com","",""))}
    @Test fun malformedCcRejected(){assertNull(RecipientRules.plan("a@example.com","bad",""))}
    @Test fun malformedToRejected(){assertNull(RecipientRules.plan("a@example.com,bad","",""))}
    @Test fun maxTo(){assertNull(RecipientRules.parseTo((1..11).joinToString(","){"x$it@example.com"}))}
    @Test fun maxCc(){assertNull(RecipientRules.parseCc((1..11).joinToString(","){"x$it@example.com"}))}
    @Test fun separatorsNormalized(){assertEquals("a@example.com, b@example.com",RecipientRules.normalizedTo("a@example.com; b@example.com"))}
    @Test fun crossFieldDedup(){val p=RecipientRules.plan("a@example.com","A@example.com,b@example.com","B@example.com,c@example.com")!!;assertEquals(listOf(1,1,1),listOf(p.to.size,p.cc.size,p.bcc.size));assertEquals(3,p.envelope.size)}
    @Test fun noEmptySegments(){assertNull(RecipientRules.parseTo("a@example.com,,b@example.com"))}
    @Test fun noHeaderInjection(){assertNull(RecipientRules.parseCc("a@example.com\r\nBcc: b@example.com"))}
    @Test fun completeCounts(){val r=DeliveryRules.result(plan,plan.envelope);assertTrue(r.complete);assertEquals(listOf(2,2,2),listOf(r.toAccepted,r.ccAccepted,r.bccAccepted))}
    @Test fun partialTo(){val r=DeliveryRules.result(plan,arrayOf(plan.to[0],plan.cc[0],plan.bcc[0]));assertFalse(r.complete);assertTrue(r.anyAccepted);assertEquals(listOf(1,1,1),listOf(r.toAccepted,r.ccAccepted,r.bccAccepted))}
    @Test fun partialExceptionCc(){val r=DeliveryRules.partial(plan,SendFailedException("partial",null,arrayOf<Address>(plan.cc[0]),null,null));assertEquals(1,r.ccAccepted);assertFalse(r.primaryAccepted)}
    @Test fun headersAndBccPrivacy(){val m=SmtpMailer.message(Session.getInstance(Properties()),"sender@example.com",plan,"1 pulse","Status: Testing");m.saveChanges();assertEquals(2,m.getRecipients(Message.RecipientType.TO).size);assertEquals(2,m.getRecipients(Message.RecipientType.CC).size);assertNull(m.getRecipients(Message.RecipientType.BCC));val out=ByteArrayOutputStream();m.writeTo(out);assertFalse(out.toString("UTF-8").contains("e@example.com"));assertFalse(out.toString("UTF-8").contains("f@example.com"))}
    @Test fun validationAllowsMultipleTo(){assertTrue(MailPrefs.validConnection("sender@example.com","abcdefghijklmnop","a@example.com,b@example.com",MailPrefs.SMTP_HOST,MailPrefs.SMTP_PORT))}
    @Test fun allCountsNoAddressLeak(){val label=DeliveryRules.result(plan,plan.envelope).label();assertEquals("SMTP accepted: TO 2/2; CC 2/2; BCC 2/2 accepted",label);assertFalse(label.contains("@"))}
}
