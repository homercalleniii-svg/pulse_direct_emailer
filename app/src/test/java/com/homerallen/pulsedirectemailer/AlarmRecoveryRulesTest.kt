package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class AlarmRecoveryRulesTest {
    private val now=10_000_000L
    private fun decide(enabled:Boolean=true,slot:Long=now,changed:Boolean=false)=AlarmRecoveryRules.decide(enabled,slot,now,changed)
    @Test fun disabled()=assertEquals(AlarmRecoveryRules.Action.NONE,decide(false))
    @Test fun missing()=assertEquals(AlarmRecoveryRules.Action.ARM_NEXT,decide(slot=0))
    @Test fun futureUntouched()=assertEquals(AlarmRecoveryRules.Action.NONE,decide(slot=now+1))
    @Test fun permissionChanged()=assertEquals(AlarmRecoveryRules.Action.REARM_EXISTING,decide(slot=now+1,changed=true))
    @Test fun due()=assertEquals(AlarmRecoveryRules.Action.RECOVER_DUE,decide())
    @Test fun delayed()=assertEquals(AlarmRecoveryRules.Action.RECOVER_DUE,decide(slot=now-60000))
    @Test fun exactCutoff()=assertEquals(AlarmRecoveryRules.Action.RECOVER_DUE,decide(slot=now-3600000))
    @Test fun expired()=assertEquals(AlarmRecoveryRules.Action.ARM_NEXT,decide(slot=now-3600001))
}
