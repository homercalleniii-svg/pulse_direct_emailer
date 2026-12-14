package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class RecoveryRulesTest {
    private val zone=ZoneId.of("UTC")
    private val now=Instant.parse("2026-12-14T10:00:00Z").toEpochMilli()
    private val end=now-2*RecoveryRules.HOUR
    private val start=end-8*RecoveryRules.HOUR
    private val night=NightSession(start,end,listOf(SleepSlice(start,end,true)),"watch")
    private fun score(n:NightSession=night)=RecoveryRules.night(listOf(n),now,zone)
    @Test fun fullSleep(){assertEquals(100,score()?.quality);assertEquals(480,score()?.sleepMinutes)}
    @Test fun missingStages(){assertNull(score(night.copy(stages=emptyList()))?.quality)}
    @Test fun gapsNotInvented(){assertNull(score(night.copy(stages=listOf(SleepSlice(start,start+RecoveryRules.HOUR,true))))?.quality)}
    @Test fun duplicatesDoNotInflate(){assertEquals(480,score(night.copy(stages=night.stages+night.stages))?.sleepMinutes)}
    @Test fun conflictingStages(){assertNull(score(night.copy(stages=night.stages+SleepSlice(start,end,false)))?.quality)}
    @Test fun interruptionsLowerScore(){val n=night.copy(stages=listOf(SleepSlice(start,end-RecoveryRules.HOUR,true),SleepSlice(end-RecoveryRules.HOUR,end,false)));assertTrue(score(n)!!.quality!!<100)}
    @Test fun ongoingExcluded(){assertNull(score(night.copy(end=now+1)))}
    @Test fun previousDayRetained(){val n=score(night.copy(start=start-24*RecoveryRules.HOUR,end=end-24*RecoveryRules.HOUR,stages=listOf(SleepSlice(start-24*RecoveryRules.HOUR,end-24*RecoveryRules.HOUR,true))));assertNotNull(n);assertEquals(480,n?.sleepMinutes);assertNull(RecoveryRules.calculate(n,null,null,null,now,zone).energy)}
    @Test fun historicalBeyondSevenDaysExcluded(){assertNull(score(night.copy(start=start-8*24*RecoveryRules.HOUR,end=end-8*24*RecoveryRules.HOUR)))}
    @Test fun previousDateWithin24hCanEstimate(){val n=score(night.copy(start=start-16*RecoveryRules.HOUR,end=end-16*RecoveryRules.HOUR,stages=listOf(SleepSlice(start-16*RecoveryRules.HOUR,end-16*RecoveryRules.HOUR,true))));assertNotNull(n);assertNotNull(RecoveryRules.calculate(n,null,null,null,now,zone).energy)}
    @Test fun latestCompletedSessionWins(){val older=night.copy(start=start-24*RecoveryRules.HOUR,end=end-24*RecoveryRules.HOUR);assertEquals(end,RecoveryRules.night(listOf(older,night),now,zone)?.end)}
    @Test fun cacheFallback(){assertEquals(score(),RecoveryRules.chooseNight(null,score(),now))}
    @Test fun newerIncompleteNotReplacedByOlderQuality(){val old=score()!!;val newer=old.copy(end=old.end+60000,start=old.start+60000,quality=null);assertEquals(newer,RecoveryRules.chooseNight(newer,old,now))}
    @Test fun noSleepNoReserve(){assertNull(RecoveryRules.calculate(null,null,null,null,now,zone).reserve)}
    @Test fun elapsedDrain(){assertEquals(94,RecoveryRules.calculate(score(),null,null,null,now,zone).reserve)}
    @Test fun stepsDrain(){assertEquals(89,RecoveryRules.calculate(score(),5000,null,null,now,zone).reserve)}
    @Test fun noMissingAsZeroEvidence(){assertEquals("Partial inputs (1/4)",RecoveryRules.calculate(score(),null,null,null,now,zone).evidence)}
    @Test fun lowHrvDrain(){val v=DailySignal(25.0,50.0,now,"watch",3);assertTrue(RecoveryRules.calculate(score(),null,v,null,now,zone).reserve!!<94)}
    @Test fun elevatedRestingDrain(){val v=DailySignal(80.0,60.0,now,"watch",3);assertEquals(82,RecoveryRules.calculate(score(),null,null,v,now,zone).reserve)}
    @Test fun noBaselineNoPenalty(){val v=DailySignal(25.0,null,now,"watch",0);assertEquals(94,RecoveryRules.calculate(score(),null,v,null,now,zone).reserve)}
    @Test fun clamp(){assertEquals(0,RecoveryRules.calculate(score()!!.copy(quality=1),100000,null,null,now,zone).reserve)}
    @Test fun expiredRecovery(){assertNull(RecoveryRules.calculate(score(),null,null,null,end+25*RecoveryRules.HOUR,zone).reserve)}
    @Test fun separateEnergy(){val n=score()!!.copy(end=now-1000);val r=RecoveryRules.calculate(n,null,null,null,now,zone);assertEquals(r.reserve!!-10,r.energy)}
    @Test fun noPersonalBaseline(){val v=MetricPoint("HRV",now,40.0,"watch");assertNull(RecoveryRules.signal(listOf(v),now,zone)?.reference)}
    @Test fun personalBaseline(){val pts=(0..3).map{MetricPoint("HRV",now-it*24*RecoveryRules.HOUR,40.0+it,"watch")};assertEquals(42.0,RecoveryRules.signal(pts,now,zone)!!.reference!!,0.01)}
    @Test fun lowNow(){val x=RecoveryRules.calculate(score()!!.copy(quality=20),null,null,null,now,zone);assertEquals(0,x.lowEtaMinutes);assertEquals("Now",RecoveryRules.lowEta(x,90))}
    @Test fun forecastWithinHorizon(){val x=RecoveryRules.calculate(score()!!.copy(quality=46),null,null,null,now,zone);assertEquals(300,x.lowEtaMinutes);assertEquals("~5h 0m",RecoveryRules.lowEta(x,90))}
    @Test fun beyondHorizon(){val x=RecoveryRules.calculate(score(),null,null,null,now,zone);assertTrue(x.lowBeyondHorizon);assertEquals(">12h",RecoveryRules.lowEta(x,90))}
    @Test fun unknownEnergyNoForecast(){assertEquals("N/A",RecoveryRules.lowEta(RecoverySnapshot(),90))}
    @Test fun asleepNoForecast(){val x=RecoveryRules.calculate(score()!!.copy(quality=46),null,null,null,now,zone);assertEquals("N/A",RecoveryRules.lowEta(x,10))}
    @Test fun unknownStateNoForecast(){val x=RecoveryRules.calculate(score()!!.copy(quality=46),null,null,null,now,zone);assertEquals("N/A",RecoveryRules.lowEta(x,null))}
    @Test fun oldSignalExcluded(){assertNull(RecoveryRules.signal(listOf(MetricPoint("HRV",now-25*RecoveryRules.HOUR,40.0,"watch")),now,zone))}
}
