package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class ProductRulesTest {
    private val now=Instant.parse("2026-12-14T18:00:00Z").toEpochMilli()
    private val zone=ZoneId.of("UTC")
    @Test fun emptyDashboard(){assertFalse(ProductRules.today(HudReport("","")).hasValue)}
    @Test fun noJournalInDashboard(){assertFalse(ProductRules.today(HudReport("","Notes: secret")).hasValue)}
    @Test fun pulseTile(){assertEquals("68 bpm",ProductRules.today(HudReport("","Pulse: 68 bpm")).pulse)}
    @Test fun energyTile(){assertEquals("76/100",ProductRules.today(HudReport("","Energy Level (est. low confidence): 76/100")).energy)}
    @Test fun noInventedEnergy(){assertNull(ProductRules.today(HudReport("","Pulse: 68 bpm")).energy)}
    @Test fun weightTile(){assertTrue(ProductRules.today(HudReport("","Weight: 150.0 lbs")).hasValue)}
    @Test fun chronologicalWeights(){val p=ProductRules.weightTrend(listOf(DailyWeight(150.0,"2026-12-14"),DailyWeight(151.0,"2026-12-13")),"2026-12-14");assertEquals("2026-12-13",p.first().day)}
    @Test fun excludesFutureAndOld(){assertTrue(ProductRules.weightTrend(listOf(DailyWeight(150.0,"2026-12-15"),DailyWeight(151.0,"2026-10-01")),"2026-12-14").isEmpty())}
    @Test fun badWeightRejected(){assertTrue(ProductRules.weightTrend(listOf(DailyWeight(Double.NaN,"2026-12-14")),"2026-12-14").isEmpty())}
    @Test fun dailyPulseMinuteWeighted(){val rows=listOf(MetricPoint("HR",now-60000,60.0,"A"),MetricPoint("HR",now-59000,60.0,"A"),MetricPoint("HR",now,100.0,"A"));assertEquals(80.0,ProductRules.dailyPulse(rows,now,zone).single().second,0.01)}
    @Test fun excludesNonPulse(){assertTrue(ProductRules.dailyPulse(listOf(MetricPoint("O2",now,98.0,"A")),now,zone).isEmpty())}
    @Test fun excludesFuturePulse(){assertTrue(ProductRules.dailyPulse(listOf(MetricPoint("HR",now+1,98.0,"A")),now,zone).isEmpty())}
    @Test fun noUnknownBroadcast(){assertFalse(ProductRules.allowedBroadcast("unknown"))}
    @Test fun noNullBroadcast(){assertFalse(ProductRules.allowedBroadcast(null))}
    @Test fun acceptsSlot(){assertTrue(ProductRules.allowedBroadcast("com.homerallen.pulsedirectemailer.SEND_SLOT"))}
    @Test fun acceptsBoot(){assertTrue(ProductRules.allowedBroadcast("android.intent.action.BOOT_COMPLETED"))}
    @Test fun retentionStrictDay(){assertEquals(true,ProductRules.retentionDay("2026-12-01",listOf("2026-12-08"),7))}
    @Test fun retentionNotRolling(){assertEquals(false,ProductRules.retentionDay("2026-12-01",listOf("2026-12-09"),7))}
    @Test fun invalidRetentionDay(){assertNull(ProductRules.retentionDay("bad",emptyList(),7))}
}
