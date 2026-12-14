package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
class WakeRulesTest {
    private val m=60_000L
    private fun add(old:WakeEpisode,minute:Int,score:Int?=90,evidence:Long=minute+1L)=WakeRules.observe(old,minute*m,score,evidence)
    @Test fun oneArousalNotSustained()=assertFalse(add(WakeEpisode(),0).sustained)
    @Test fun twoObservationsNotSustained()=assertFalse(add(add(WakeEpisode(),0),15).sustained)
    @Test fun threeOver30Minutes()=assertTrue(add(add(add(WakeEpisode(),0),15),30).sustained)
    @Test fun threeTooClose()=assertFalse(add(add(add(WakeEpisode(),0),5),10).sustained)
    @Test fun weakMotionResets()=assertEquals(WakeEpisode(),add(add(WakeEpisode(),0),15,60))
    @Test fun unknownResets()=assertEquals(WakeEpisode(),add(add(WakeEpisode(),0),15,null))
    @Test fun missingTimedEvidenceResets()=assertEquals(WakeEpisode(),add(add(WakeEpisode(),0),15,95,0))
    @Test fun duplicateEvidenceDoesNotAccumulate()=assertEquals(1,add(add(WakeEpisode(),0),15,95,1).count)
    @Test fun longGapResets()=assertEquals(1,add(add(WakeEpisode(),0),30).count)
    @Test fun clockRollbackResets()=assertEquals(1,add(add(WakeEpisode(),15),0).count)
    @Test fun exactThreshold()=assertEquals(1,add(WakeEpisode(),0,85).count)
}
