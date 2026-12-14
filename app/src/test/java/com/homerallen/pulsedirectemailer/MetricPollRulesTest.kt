package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class MetricPollRulesTest {
    @Test fun allAvailable()=assertTrue(MetricPollRules.missing(true,true,true,true).isEmpty())
    @Test fun screenshotMissing()=assertEquals(listOf("pulse","SpO2"),MetricPollRules.missing(false,false,false,true))
    @Test fun stalePulse()=assertEquals(listOf("fresh pulse"),MetricPollRules.missing(true,false,true,true))
    @Test fun unknownState()=assertEquals(listOf("sleep/wake"),MetricPollRules.missing(true,true,true,false))
    @Test fun allMissing()=assertEquals(listOf("pulse","SpO2","sleep/wake"),MetricPollRules.missing(false,false,false,false))
    @Test fun keepTrying()=assertTrue(MetricPollRules.continuePolling(14999,listOf("pulse")))
    @Test fun stopAtDeadline()=assertFalse(MetricPollRules.continuePolling(15000,listOf("pulse")))
    @Test fun stopWhenComplete()=assertFalse(MetricPollRules.continuePolling(0,emptyList()))
    @Test fun delayCapped()=assertEquals(3000L,MetricPollRules.nextDelay(0))
    @Test fun delayRemaining()=assertEquals(500L,MetricPollRules.nextDelay(14500))
    @Test fun noNegativeDelay()=assertEquals(0L,MetricPollRules.nextDelay(16000))
}
