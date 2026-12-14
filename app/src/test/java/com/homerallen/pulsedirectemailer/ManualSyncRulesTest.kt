package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class ManualSyncRulesTest {
    @Test fun launchWaitsTwoMinutes()=assertEquals(120000L,ManualSyncRules.delayMs(true,true))
    @Test fun failedLaunchNoDelay()=assertEquals(0L,ManualSyncRules.delayMs(true,false))
    @Test fun disabledNoDelay()=assertEquals(0L,ManualSyncRules.delayMs(false,true))
    @Test fun activeTicket()=assertTrue(ManualSyncRules.current("a","a",100,120100))
    @Test fun expiredTicket()=assertFalse(ManualSyncRules.current("a","a",100,1800101))
    @Test fun cancelledTicket()=assertFalse(ManualSyncRules.current(null,"a",100,120100))
    @Test fun replacedTicket()=assertFalse(ManualSyncRules.current("b","a",100,120100))
    @Test fun clockRollback()=assertFalse(ManualSyncRules.current("a","a",100,99))
    @Test fun delayedNotDirectWake()=assertFalse(ManualSyncRules.manualEvidence(120000,100,120100))
    @Test fun immediateManualWake()=assertTrue(ManualSyncRules.manualEvidence(0,100,101))
    @Test fun staleManualWake()=assertFalse(ManualSyncRules.manualEvidence(0,100,30101))
}
