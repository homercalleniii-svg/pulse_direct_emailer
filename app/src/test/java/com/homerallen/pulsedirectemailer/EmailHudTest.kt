package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class EmailHudTest {
    private val now=Instant.parse("2026-12-14T15:55:06Z")
    private val zone=ZoneId.of("America/New_York")
    private val s=PulseSummary(null,0,"awake","Health Connect","none","unavailable","SECRET_LAB_MARKER",likelihood=Likelihood(95,"Direct manual interaction"),windowEnd=now,stateObservedWall=now.toEpochMilli())
    private val n=NightRecovery(now.toEpochMilli()-9*3600000,now.toEpochMilli()-3600000,480,95,100,90,"watch")
    private val r=RecoverySnapshot(night=n,energy=66,evidence="Estimated from dated sleep; 4/5 inputs",lowEtaMinutes=180)
    private fun render(summary:PulseSummary=s,lab:Boolean=false,wake:String="Sustained wake not established",kind:String="Manual",slot:Long?=null,duration:Long?=null)=EmailHud.render(summary,"1.26",kind,now,zone,wake,slot,duration,lab)
    @Test fun compactSections(){assertEquals("Pulse: 89 bpm\nAwake: true (95% est.)\nEnergy Level (est. moderate confidence): 66/100",render(s.copy(avgBpm=89,recovery=r)).body)}
    @Test fun noLabByDefault()=assertFalse(render().body.contains("SECRET_LAB_MARKER"))
    @Test fun labFlagNeverLeaks()=assertFalse(render(lab=true).body.contains("SECRET_LAB_MARKER"))
    @Test fun missingNeverInvented(){assertEquals("Pulse: awaiting reading\nAwake: true (95% est.)\nEnergy Level: awaiting data",render().body);assertFalse(render().body.contains("N/A"))}
    @Test fun staleFlag(){assertTrue(render(s.copy(avgBpm=78,pulseCoverage=PulseCoverage(2,57,2,2,false,false))).body.contains("78 bpm (stale)"))}
    @Test fun sparseFlag(){assertTrue(render(s.copy(avgBpm=80,pulseCoverage=PulseCoverage(2,1,2,2,true,false))).body.contains("(sparse)"))}
    @Test fun unknownState()=assertTrue(render(s.copy(likelihood=Likelihood(null,"Conflict"))).body.contains("Awake: unknown"))
    @Test fun sleepingScore()=assertTrue(render(s.copy(likelihood=Likelihood(10,"Wearable"))).body.contains("Awake: false (90% est.)"))
    @Test fun sustainedWake()=assertEquals(render().body,render(wake="Sustained wake (est.): 0h 30m observed").body)
    @Test fun noFalseSustained()=assertFalse(render().body.contains("Sustained wake"))
    @Test fun scheduledTimestamp()=assertEquals(render().body,render(kind="Scheduled",slot=now.toEpochMilli()).body)
    @Test fun sleepAlert()=assertEquals(3,render(kind="Sleep alert",duration=75*60_000L).body.lines().size)
    @Test fun oxygenNeverInEmail()=assertEquals(render().body,render(s.copy(avgSpo2=97.0,oxygenLatestWall=now.toEpochMilli())).body)
    @Test fun latestAndPeak()=assertEquals(render(s.copy(avgBpm=89)).body,render(s.copy(avgBpm=89,latestHeart=MetricPoint("HR",now.toEpochMilli(),82.0,"BLE"),peakHeart=96)).body)
    @Test fun onlyOneEnergyMetric(){val out=render(s.copy(recovery=r.copy(reserve=76)));assertTrue(out.body.contains("66/100"));assertFalse(out.body.contains("Reserve"));assertFalse(out.body.contains("ETA"));assertEquals(3,out.body.lines().size)}
    @Test fun historicalSleepDatedNoEnergy(){assertFalse(render(s.copy(recovery=RecoverySnapshot(night=n))).body.contains("90/100"))}
    @Test fun incompleteStagesSessionOnly(){assertTrue(render(s.copy(recovery=r.copy(night=n.copy(quality=null),evidence="Low confidence: sleep-session duration proxy; 3/5 inputs"))).body.contains("est. low confidence"))}
    @Test fun missingEtaOmitted(){assertFalse(render(s.copy(recovery=r.copy(lowEtaMinutes=null))).body.contains("ETA"))}
    @Test fun fixedSubjectAcrossReports(){assertEquals("1 pulse",render().subject);assertEquals("1 pulse",render(kind="Scheduled").subject);assertEquals("1 pulse",render(kind="Sleep alert").subject)}
    @Test fun activePhoneLabel(){assertTrue(render(s.copy(likelihood=Likelihood(99,"Active phone interaction observed (15s window)"))).body.contains("Awake: true (99% est.)"))}
    @Test fun noHeader(){assertFalse(render().body.contains("Homer"));assertEquals(3,render().body.lines().size)}
    @Test fun noHtmlOrMarkdownMarkup(){val b=render().body;assertFalse(b.contains("<html"));assertFalse(b.contains("**"));assertEquals(3,b.lines().size)}
    @Test fun historicalAlwaysLowConfidence(){assertEquals("low",EmailHud.energyConfidence(r.copy(evidence="Low confidence: historical sleep pattern; 5/5 inputs")))}
    @Test fun tiedStateUnknown(){assertTrue(render(s.copy(likelihood=Likelihood(50,"Equal evidence"))).body.contains("Awake: unknown"))}
}
