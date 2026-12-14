package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class RecipientRulesTest {
    @Test fun blankAllowed()=assertEquals("",RecipientRules.normalizedBcc("  "))
    @Test fun singleAddress()=assertEquals("a@example.com",RecipientRules.normalizedBcc("a@example.com"))
    @Test fun multipleAddresses()=assertEquals("a@example.com, b@example.org",RecipientRules.normalizedBcc("a@example.com,b@example.org"))
    @Test fun duplicateRemoved()=assertEquals("a@example.com",RecipientRules.normalizedBcc("a@example.com,A@example.com"))
    @Test fun invalidAddressRejected()=assertNull(RecipientRules.parseBcc("not-an-address"))
    @Test fun injectionRejected()=assertNull(RecipientRules.parseBcc("a@example.com\r\nCc: b@example.com"))
    @Test fun groupRejected()=assertNull(RecipientRules.parseBcc("Group: a@example.com;"))
    @Test fun displayNameRejected()=assertNull(RecipientRules.parseBcc("Person <a@example.com>"))
    @Test fun maxRecipients()=assertNull(RecipientRules.parseBcc((1..11).joinToString(","){"user$it@example.com"}))
    @Test fun envelopeIncludesBlindCopies()=assertEquals(listOf("to@example.com","hidden@example.com"),RecipientRules.envelope("to@example.com","hidden@example.com").map{it.address})
    @Test fun duplicatePrimaryNotResent()=assertEquals(1,RecipientRules.envelope("to@example.com","TO@example.com").size)
    @Test fun emptyBccPrimaryOnly()=assertEquals(1,RecipientRules.envelope("to@example.com","").size)
}
