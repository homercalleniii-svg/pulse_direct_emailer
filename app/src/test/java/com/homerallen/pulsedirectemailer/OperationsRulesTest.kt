package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
class OperationsRulesTest {
    @Test fun disabledNeverArmed()=assertEquals("OFF",OperationsRules.alarmStatus(false,100,1))
    @Test fun noRegistration()=assertTrue(OperationsRules.alarmStatus(true,0,100).contains("no recorded"))
    @Test fun futureRegistration()=assertTrue(OperationsRules.alarmStatus(true,200,100).startsWith("ARMED"))
    @Test fun dueNotArmed()=assertTrue(OperationsRules.alarmStatus(true,100,100).startsWith("DUE"))
    @Test fun pastNotArmed()=assertTrue(OperationsRules.alarmStatus(true,99,100).startsWith("DUE"))
    @Test fun noHeartbeat()=assertTrue(OperationsRules.heartbeatStatus(true,0,100).startsWith("Waiting"))
    @Test fun delayedHeartbeat()=assertTrue(OperationsRules.heartbeatStatus(true,1,26*60_000L).startsWith("Delayed"))
    @Test fun clockChange()=assertTrue(OperationsRules.heartbeatStatus(true,200,100).startsWith("Clock changed"))
    @Test fun recentHeartbeat()=assertTrue(OperationsRules.heartbeatStatus(true,1,15*60_000L).startsWith("Recent"))
    @Test fun disabledHeartbeat()=assertEquals("OFF",OperationsRules.heartbeatStatus(false,1,100))
}
