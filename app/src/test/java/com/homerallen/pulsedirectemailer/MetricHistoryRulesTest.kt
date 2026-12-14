package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
class MetricHistoryRulesTest {
    private val now=10_000_000L
    private fun hr(age:Int,value:Double,source:String="Garmin")=MetricPoint("HR",now-age*1000L,value,source)
    @Test fun betterCoverageNotHigherBpm(){val p=listOf(hr(3000,70.0),hr(2400,80.0),hr(0,150.0,"BLE"));assertEquals("Garmin",MetricHistoryRules.best(p,"HR",now)?.source)}
    @Test fun liveSeparateFromMean(){val p=listOf(hr(3000,70.0),hr(2400,80.0),hr(0,150.0,"BLE"));assertEquals(75.0,MetricHistoryRules.best(p,"HR",now)!!.mean,0.001);assertEquals(150.0,MetricHistoryRules.latest(p,"HR",now)!!.value,0.001)}
    @Test fun peakAcrossSources()=assertEquals(150.0,MetricHistoryRules.peak(listOf(hr(100,70.0),hr(0,150.0,"BLE")),"HR",now)!!,0.001)
    @Test fun duplicateTimesNoWeight(){val p=listOf(hr(120,60.0),hr(120,60.0),hr(0,80.0));assertEquals(70.0,MetricHistoryRules.best(p,"HR",now)!!.mean,0.001)}
    @Test fun minuteWeight(){val p=listOf(hr(180,60.0),hr(179,60.0),hr(178,60.0),hr(0,100.0));assertEquals(80.0,MetricHistoryRules.best(p,"HR",now)!!.mean,0.001)}
    @Test fun oldExcluded()=assertNull(MetricHistoryRules.best(listOf(hr(3601,80.0)),"HR",now))
    @Test fun futureExcluded()=assertNull(MetricHistoryRules.best(listOf(hr(-1,80.0)),"HR",now))
    @Test fun invalidExcluded()=assertNull(MetricHistoryRules.best(listOf(hr(0,301.0)),"HR",now))
    @Test fun oxygenSeparate(){val p=listOf(hr(0,80.0),MetricPoint("O2",now,97.0,"Garmin"));assertEquals(97.0,MetricHistoryRules.best(p,"O2",now)!!.mean,0.001)}
    @Test fun ble8Bit()=assertEquals(82,MetricHistoryRules.parseHeartRate(byteArrayOf(0,82)))
    @Test fun ble16Bit()=assertEquals(260,MetricHistoryRules.parseHeartRate(byteArrayOf(1,4,1)))
    @Test fun bleNoContact()=assertNull(MetricHistoryRules.parseHeartRate(byteArrayOf(4,82)))
    @Test fun bleTruncated()=assertNull(MetricHistoryRules.parseHeartRate(byteArrayOf(1,82)))
    @Test fun bleInvalid()=assertNull(MetricHistoryRules.parseHeartRate(byteArrayOf(0,0)))
}
