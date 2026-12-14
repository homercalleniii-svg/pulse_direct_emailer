package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class DailyRulesTest {
    private val now=Instant.parse("2026-12-14T15:00:00Z").toEpochMilli()
    private val zone=ZoneId.of("America/New_York")
    private val c=EnergyCheckIn(now,8,8,2,2,4)
    @Test fun validWeight(){assertEquals(150.5,DailyRules.weight("150.5")!!,0.01)}
    @Test fun invalidWeight(){for(v in listOf("NaN","Infinity","0","-1","1001",""))assertNull(DailyRules.weight(v))}
    @Test fun localDay(){assertEquals("2026-12-13",DailyRules.day(Instant.parse("2026-12-14T02:00:00Z").toEpochMilli(),zone))}
    @Test fun todayWeight(){val w=DailyWeight(150.0,"2026-12-14");assertEquals(w,DailyRules.today(w,now,zone))}
    @Test fun oldWeightNotReported(){assertNull(DailyRules.today(DailyWeight(150.0,"2026-12-13"),now,zone))}
    @Test fun invalidCheckIn(){assertFalse(DailyRules.valid(c.copy(energy=11)));assertFalse(DailyRules.valid(c.copy(awakeHours=25)))}
    @Test fun futureCheckIn(){assertFalse(DailyRules.fresh(c.copy(time=now+1),now))}
    @Test fun expires(){assertFalse(DailyRules.fresh(c,now+DailyRules.MAX_CHECKIN_MS))}
    @Test fun freshSubjectiveFallback(){val r=DailyRules.blend(null,c,now)!!;assertNotNull(r.energy);assertTrue(r.evidence.startsWith("Low confidence"))}
    @Test fun blendSensor(){val r=DailyRules.blend(RecoverySnapshot(energy=40,asOf=now),c,now)!!;assertTrue(r.energy!!>40);assertTrue(r.energy!!<DailyRules.subjective(c)!!)}
    @Test fun staleDoesNotChangeSensor(){val r=RecoverySnapshot(energy=40);assertEquals(r,DailyRules.blend(r,c,now+DailyRules.MAX_CHECKIN_MS))}
    @Test fun noForecastReuse(){assertNull(DailyRules.blend(RecoverySnapshot(energy=40,lowEtaMinutes=90,asOf=now),c,now)!!.lowEtaMinutes)}
    @Test fun sleepinessChangesEstimate(){assertTrue(DailyRules.subjective(c)!!>DailyRules.subjective(c.copy(sleepiness=10))!!)}
    @Test fun emailWeightFourthLine(){val s=PulseSummary(89,1,"awake","watch",Instant.ofEpochMilli(now).toString(),"mean","",likelihood=Likelihood(99,"test"),stateObservedWall=now);val r=EmailHud.render(s,"2.0","Manual",Instant.ofEpochMilli(now),zone,"",dailyWeight=DailyWeight(150.0,"2026-12-14"));assertEquals(3,r.body.lines().size);assertEquals("Weight: 150.0 lbs",r.body.lines().last())}
    @Test fun oldWeightOmitted(){val s=PulseSummary(89,1,"awake","watch","none","mean","");val r=EmailHud.render(s,"2.0","Manual",Instant.ofEpochMilli(now),zone,"",dailyWeight=DailyWeight(150.0,"2026-12-13"));assertEquals("",r.body)}
}
