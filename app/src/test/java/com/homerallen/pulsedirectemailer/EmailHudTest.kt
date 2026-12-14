package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class EmailHudTest {
    private val now=Instant.parse("2026-12-14T15:55:06Z")
    private val zone=ZoneId.of("America/New_York")
    private val s=PulseSummary(null,0,"awake","Health Connect","none","unavailable","SECRET_LAB_MARKER",likelihood=Likelihood(95,"Direct manual interaction"),windowEnd=now,pollStats=PollStats(15000,5,0,listOf("pulse","SpO2")))
    private fun render(summary:PulseSummary=s,lab:Boolean=false,wake:String="Sustained wake not established",kind:String="Manual",slot:Long?=null,duration:Long?=null)=EmailHud.render(summary,"1.14",kind,now,zone,wake,slot,duration,lab)
    @Test fun compactSections(){val b=render().body;assertTrue(b.contains("01 / VITALS"));assertTrue(b.contains("02 / CONSCIOUS STATE"));assertTrue(b.contains("03 / ACQUISITION"))}
    @Test fun noLabByDefault()=assertFalse(render().body.contains("SECRET_LAB_MARKER"))
    @Test fun labOptIn()=assertTrue(render(lab=true).body.contains("SECRET_LAB_MARKER"))
    @Test fun missingNeverInvented(){val r=render();assertTrue(r.subject.contains("N/A"));assertTrue(r.body.contains("No synced readings"))}
    @Test fun staleFlag(){val r=render(s.copy(avgBpm=78,sampleCount=2,pulseCoverage=PulseCoverage(2,57,2,2,false,false)));assertTrue(r.subject.contains("78 BPM (stale)"));assertTrue(r.body.contains("57m ago"))}
    @Test fun sparseFlag(){val r=render(s.copy(avgBpm=80,pulseCoverage=PulseCoverage(2,1,2,2,true,false)));assertTrue(r.subject.contains("(sparse)"))}
    @Test fun unknownState()=assertTrue(render(s.copy(likelihood=Likelihood(null,"Conflict"))).body.contains("UNDETERMINED"))
    @Test fun sleepingScore()=assertTrue(render(s.copy(likelihood=Likelihood(10,"Wearable"))).body.contains("90% est."))
    @Test fun sustainedWake()=assertTrue(render(wake="Sustained wake (est.): 0h 30m observed").subject.contains("Sustained wake"))
    @Test fun noFalseSustained()=assertFalse(render().subject.contains("Sustained wake"))
    @Test fun scheduledTimestamp()=assertTrue(render(kind="Scheduled",slot=now.toEpochMilli()).body.contains("Scheduled: Dec 14, 2026 • 10:55:06 EST"))
    @Test fun sleepAlert()=assertTrue(render(kind="Sleep alert",duration=75*60_000L).body.contains("Sleep alert: 1h 15m observed (est.)"))
    @Test fun pollStats(){val b=render().body;assertTrue(b.contains("15.0s • 5 queries"));assertTrue(b.contains("Pending: pulse, SpO₂"))}
    @Test fun providerOnlyWhenKnown(){assertFalse(render().body.contains("Garmin Connect"));assertTrue(render(s.copy(dataOrigins=setOf("com.garmin.android.apps.connectmobile"))).body.contains("Provider: Garmin Connect"))}
    @Test fun noHtmlOrMarkdownMarkup(){val b=render().body;assertFalse(b.contains("<html"));assertFalse(b.contains("**"));assertFalse(b.contains("SECRET_LAB_MARKER"))}
}
