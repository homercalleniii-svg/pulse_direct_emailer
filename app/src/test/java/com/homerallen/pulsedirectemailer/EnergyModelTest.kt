package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
import java.time.Instant
import java.time.ZoneId
class EnergyModelTest {
    private val zone=ZoneId.of("UTC")
    private val now=Instant.parse("2026-12-14T12:00:00Z").toEpochMilli()
    private val h=RecoveryRules.HOUR
    private val n=NightRecovery(now-12*h,now-4*h,480,95,100,90,"watch")
    private val old=n.copy(start=n.start-24*h,end=n.end-24*h)
    private val pulse=(1..4).map{MetricPoint("HR",now-it*60000L,85.0,"watch")}
    private fun estimate(night:NightRecovery?=n,points:List<MetricPoint> = pulse,steps:Long?=null,hrv:DailySignal?=null,rest:DailySignal?=null)=EnergyModel.estimate(night,listOfNotNull(night),steps,hrv,rest,points,now,zone)
    @Test fun actualSleep(){assertEquals(78,estimate().energy)}
    @Test fun yesterdayWithPulse(){val r=estimate(old);assertEquals(78,r.energy);assertTrue(r.evidence.startsWith("Low confidence"));assertEquals(old,r.night);assertNull(r.lowEtaMinutes)}
    @Test fun yesterdayWithoutCurrentEvidence(){assertNull(estimate(old,emptyList()).energy)}
    @Test fun noSleepNoInventedEstimate(){assertNull(estimate(null).energy)}
    @Test fun incompleteSessionProxy(){val r=estimate(n.copy(quality=null,sleepMinutes=null));assertEquals(63,r.energy);assertTrue(r.evidence.contains("duration proxy"));assertNull(r.lowEtaMinutes)}
    @Test fun stepsReduce(){assertEquals(73,estimate(steps=5000).energy)}
    @Test fun hrvAndRestingReduce(){val r=estimate(hrv=DailySignal(30.0,60.0,now,"watch",3),rest=DailySignal(70.0,60.0,now,"watch",3));assertTrue(r.energy!!<78)}
    @Test fun stalePulseCannotAnchor(){assertNull(estimate(old,pulse.map{it.copy(time=it.time-h)}).energy)}
    @Test fun oldHistoryRejected(){assertNull(estimate(old.copy(start=old.start-8*24*h,end=old.end-8*24*h)).energy)}
    @Test fun matchedPulseStrain(){val prior=(1..40).map{MetricPoint("HR",now-h-it*60000L,65.0,"watch")};assertEquals(5.0,EnergyModel.pulseDrain(pulse+prior,now)!!,0.01)}
    @Test fun otherSourceNotCompared(){val prior=(1..40).map{MetricPoint("HR",now-h-it*60000L,65.0,"other")};assertNull(EnergyModel.pulseDrain(pulse+prior,now))}
    @Test fun syncRequiresEnergy(){assertFalse(SyncEnergyRules.ready(true,RecoverySnapshot(),10000,10000,2))}
    @Test fun settleWindow(){assertFalse(SyncEnergyRules.ready(true,estimate(),9999,10000,1));assertTrue(SyncEnergyRules.ready(true,estimate(),10000,10000,1))}
    @Test fun historyNeedsSecondRead(){assertFalse(SyncEnergyRules.ready(true,estimate(old),10000,10000,1));assertTrue(SyncEnergyRules.ready(true,estimate(old),10000,10000,2))}
}
