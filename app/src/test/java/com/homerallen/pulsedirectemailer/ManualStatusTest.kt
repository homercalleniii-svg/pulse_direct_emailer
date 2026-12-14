package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class ManualStatusTest {
    private val now=Instant.parse("2026-12-14T18:00:00Z")
    private val zone=ZoneId.of("UTC")
    private val empty=PulseSummary(null,0,"unknown","watch","none","unavailable","")
    private fun report(s:PulseSummary=empty,status:String?=null,kind:String="Manual",weight:DailyWeight?=null)=EmailHud.render(s,"2.0",kind,now,zone,"",dailyWeight=weight,currentStatus=status)
    @Test fun trimApplied(){assertEquals("Swimming",ManualStatusRules.normalize("  Swimming  "))}
    @Test fun emptyIsClear(){assertEquals("",ManualStatusRules.normalize("   "))}
    @Test fun multilineRejected(){assertNull(ManualStatusRules.normalize("Swimming\nAwake: false"));assertNull(ManualStatusRules.normalize("x\r\ny"))}
    @Test fun controlRejected(){assertNull(ManualStatusRules.normalize("x\u0000"));assertNull(ManualStatusRules.normalize("x\u2028y"))}
    @Test fun lengthBoundary(){assertEquals("x".repeat(120),ManualStatusRules.normalize("x".repeat(120)));assertNull(ManualStatusRules.normalize("x".repeat(121)))}
    @Test fun noAutomaticActivity(){assertFalse(report(empty.copy(avgBpm=160)).body.contains("Status:"))}
    @Test fun manualOnly(){assertEquals("Status: Swimming",report(status="Swimming").body)}
    @Test fun clearedStatusOmitted(){assertEquals("",report(status=" ").body)}
    @Test fun invalidStatusOmitted(){assertEquals("",report(status="Swimming\nInjected").body)}
    @Test fun allEmptyNoTransmission(){assertFalse(report().hasContent)}
    @Test fun zeroEnergyNotEmpty(){assertEquals("Energy Level (est. low confidence): 0/100",report(empty.copy(recovery=RecoverySnapshot(energy=0,asOf=now.toEpochMilli()))).body)}
    @Test fun staleEnergyOmitted(){assertEquals("",report(empty.copy(recovery=RecoverySnapshot(energy=80,asOf=now.minusSeconds(601).toEpochMilli()))).body)}
    @Test fun futureEnergyOmitted(){assertEquals("",report(empty.copy(recovery=RecoverySnapshot(energy=80,asOf=now.plusSeconds(1).toEpochMilli()))).body)}
    @Test fun staleStateOmitted(){assertEquals("",report(empty.copy(likelihood=Likelihood(95,"old"),stateObservedWall=now.minusSeconds(600).toEpochMilli())).body)}
    @Test fun freshPulseRequiresTimestamp(){assertEquals("",report(empty.copy(avgBpm=89)).body)}
    @Test fun freshPulseWithTimestamp(){assertEquals("Pulse: 89 bpm",report(empty.copy(avgBpm=89,sampleCount=2,latestSampleIso=now.toString())).body)}
    @Test fun futurePulseOmitted(){assertEquals("",report(empty.copy(avgBpm=89,latestSampleIso=now.plusSeconds(1).toString())).body)}
    @Test fun manualStatusDoesNotOverrideAwake(){val s=empty.copy(likelihood=Likelihood(99,"phone"),stateObservedWall=now.toEpochMilli());assertEquals("Awake: true (99% est.)\nStatus: Sleeping",report(s,"Sleeping").body)}
    @Test fun allReportKinds(){for(k in listOf("Manual","Scheduled","Sleep alert"))assertEquals("Status: Working out",report(status="Working out",kind=k).body)}
    @Test fun statusAfterWeight(){assertEquals("Weight: 150.0 lbs\nStatus: Walking",report(status="Walking",weight=DailyWeight(150.0,"2026-12-14")).body)}
}
