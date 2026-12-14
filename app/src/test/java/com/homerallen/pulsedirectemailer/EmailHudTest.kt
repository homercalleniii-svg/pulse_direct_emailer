package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class EmailHudTest {
    private val now=Instant.parse("2026-12-14T15:55:06Z")
    private val zone=ZoneId.of("America/New_York")
    private val s=PulseSummary(null,0,"awake","Health Connect","none","unavailable","SECRET_LAB_MARKER",likelihood=Likelihood(95,"Direct manual interaction"),windowEnd=now,stateObservedWall=now.toEpochMilli())
    private fun render(summary:PulseSummary=s,lab:Boolean=false,wake:String="Sustained wake not established",kind:String="Manual",slot:Long?=null,duration:Long?=null)=EmailHud.render(summary,"1.18",kind,now,zone,wake,slot,duration,lab)
    @Test fun compactSections(){val b=render().body;assertEquals(5,b.lines().size);assertTrue(b.contains("Heart rate:"));assertTrue(b.contains("Sleep:"));assertTrue(b.contains("State:"))}
    @Test fun noLabByDefault()=assertFalse(render().body.contains("SECRET_LAB_MARKER"))
    @Test fun labFlagNeverLeaks()=assertFalse(render(lab=true).body.contains("SECRET_LAB_MARKER"))
    @Test fun missingNeverInvented(){val r=render();assertFalse(r.subject.contains("N/A"));assertFalse(r.body.contains("N/A"));assertTrue(r.body.contains("Missing/stale"))}
    @Test fun staleFlag(){val r=render(s.copy(avgBpm=78,sampleCount=2,pulseCoverage=PulseCoverage(2,57,2,2,false,false)));assertTrue(r.body.contains("78 bpm (stale)"))}
    @Test fun sparseFlag(){val r=render(s.copy(avgBpm=80,pulseCoverage=PulseCoverage(2,1,2,2,true,false)));assertTrue(r.body.contains("(sparse)"))}
    @Test fun unknownState()=assertTrue(render(s.copy(likelihood=Likelihood(null,"Conflict"))).body.contains("State: Unknown"))
    @Test fun sleepingScore()=assertTrue(render(s.copy(likelihood=Likelihood(10,"Wearable"))).body.contains("Asleep 90% est."))
    @Test fun sustainedWake()=assertTrue(render(wake="Sustained wake (est.): 0h 30m observed").body.contains("0h 30m observed"))
    @Test fun noFalseSustained()=assertFalse(render().subject.contains("Sustained wake"))
    @Test fun scheduledTimestamp()=assertTrue(render(kind="Scheduled",slot=now.toEpochMilli()).body.contains("Slot Dec 14, 10:55 EST"))
    @Test fun sleepAlert()=assertTrue(render(kind="Sleep alert",duration=75*60_000L).body.contains("Sleep alert 1h 15m est."))
    @Test fun oxygenNeverInEmail(){val r=render(s.copy(avgSpo2=97.0,oxygenLatestWall=now.toEpochMilli()));assertFalse(r.subject.contains("SpO"));assertFalse(r.body.contains("97.0%"));assertFalse(r.body.contains("oxygen",true))}
    @Test fun latestAndPeak(){val b=render(s.copy(latestHeart=MetricPoint("HR",now.toEpochMilli(),82.0,"BLE"),peakHeart=96)).body;assertTrue(b.contains("Latest: 82 bpm | Peak: 96 bpm"))}
    @Test fun onlyOneEnergyMetric(){val r=render(s.copy(recovery=RecoverySnapshot(reserve=76,energy=66,lowEtaMinutes=180)));assertEquals("1 pulse",r.subject);assertTrue(r.body.contains("Energy: 66/100"));assertTrue(r.body.contains("ETA to low: ~3h 0m"));assertFalse(r.subject.contains("Reserve"));assertFalse(r.body.contains("Reserve"));assertEquals(5,r.body.lines().size)}
    @Test fun historicalSleepDatedNoEnergy(){val end=now.minusSeconds(30*3600).toEpochMilli();val n=NightRecovery(end-8*RecoveryRules.HOUR,end,457,85,100,68,"watch");val r=render(s.copy(recovery=RecoverySnapshot(night=n)));assertTrue(r.body.contains("Latest sleep (Dec 13)"));assertTrue(r.body.contains("7h 37m"));assertFalse(r.body.contains("Energy:"));assertFalse(r.body.contains("N/A"))}
    @Test fun incompleteStagesSessionOnly(){val end=now.minusSeconds(7200).toEpochMilli();val n=NightRecovery(end-8*RecoveryRules.HOUR,end,null,null,0,null,"watch");val r=render(s.copy(recovery=RecoverySnapshot(night=n)));assertTrue(r.body.contains("8h 0m session"));assertFalse(r.body.contains("Quality"));assertFalse(r.body.contains("N/A"))}
    @Test fun missingEtaOmitted(){val r=render(s.copy(recovery=RecoverySnapshot(energy=70)));assertTrue(r.body.contains("Energy: 70/100"));assertFalse(r.body.contains("ETA to low"));assertFalse(r.body.contains("N/A"))}
    @Test fun fixedSubjectAcrossReports(){assertEquals("1 pulse",render().subject);assertEquals("1 pulse",render(s.copy(avgBpm=89),kind="Scheduled").subject);assertEquals("1 pulse",render(kind="Sleep alert",duration=3600000L).subject)}
    @Test fun activePhoneLabel(){val r=render(s.copy(likelihood=Likelihood(99,"Active phone interaction observed (15s window)")));assertTrue(r.body.contains("Awake • active phone use (high confidence)"));assertFalse(r.body.contains("100%"))}
    @Test fun personalizedHeader(){val r=render();assertTrue(r.body.lines().first().startsWith("Homer • PULSE / BRIEFING"));assertEquals(5,r.body.lines().size)}
    @Test fun noHtmlOrMarkdownMarkup(){val b=render().body;assertFalse(b.contains("<html"));assertFalse(b.contains("**"));assertEquals(5,b.lines().size)}
}
