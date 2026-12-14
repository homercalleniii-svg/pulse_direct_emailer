package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
class BriefingRulesTest {
    private val now=10_000_000L
    private val s=PulseSummary(78,60,"awake","Health Connect",Instant.ofEpochMilli(now).toString(),"average","lab",avgSpo2=97.0,spo2Count=2,likelihood=Likelihood(90,"test"),pulseCoverage=PulseCoverage(60,0,59,1,true,true),oxygenLatestWall=now,stateObservedWall=now)
    @Test fun allFresh()=assertTrue(BriefingRules.missing(s,now).isEmpty())
    @Test fun oldOxygenDoesNotBlock()=assertTrue(BriefingRules.missing(s.copy(oxygenLatestWall=now-600000),now).isEmpty())
    @Test fun noOxygenTimestampDoesNotBlock()=assertTrue(BriefingRules.missing(s.copy(oxygenLatestWall=null),now).isEmpty())
    @Test fun absentOxygenDoesNotBlock()=assertTrue(BriefingRules.missing(s.copy(avgSpo2=null,spo2Count=0,oxygenLatestWall=null),now).isEmpty())
    @Test fun absentOxygenDoesNotMaskMissingPulse()=assertEquals(listOf("pulse"),BriefingRules.missing(s.copy(avgBpm=null,avgSpo2=null,oxygenLatestWall=null),now))
    @Test fun futureTimestamp()=assertFalse(BriefingRules.fresh(now+1,now))
    @Test fun missingState()=assertEquals(listOf("sleep/wake"),BriefingRules.missing(s.copy(likelihood=Likelihood(null,"unknown")),now))
    @Test fun oldState()=assertEquals(listOf("sleep/wake"),BriefingRules.missing(s.copy(stateObservedWall=now-600000),now))
    @Test fun missingPulse()=assertEquals(listOf("pulse"),BriefingRules.missing(s.copy(avgBpm=null),now))
    @Test fun stalePulse()=assertEquals(listOf("fresh pulse"),BriefingRules.missing(s.copy(latestSampleIso=Instant.ofEpochMilli(now-600000).toString()),now))
    @Test fun boundaryFresh()=assertTrue(BriefingRules.fresh(now-599999,now))
    @Test fun normalBudget()=assertEquals(15000L,BriefingRules.budget(false,now,now))
    @Test fun garminBudget()=assertEquals(120000L,BriefingRules.budget(true,now,now))
    @Test fun remainingBudget()=assertEquals(60000L,BriefingRules.budget(true,now-60000,now))
    @Test fun expiredBudget()=assertEquals(0L,BriefingRules.budget(true,now-120001,now))
    @Test fun fixedGmail(){assertEquals("smtp.gmail.com",MailPrefs.SMTP_HOST);assertEquals(465,MailPrefs.SMTP_PORT);assertTrue(MailPrefs.SMTP_SSL)}
}
