package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
import java.time.Instant
class PulseCoverageTest {
    private val now=Instant.parse("2026-12-14T15:41:23Z")
    private fun assess(vararg ages:Long)=PulseCoverageRules.assess(now,ages.map{now.minusSeconds(it*60)})
    @Test fun screenshotTwoOldSamples(){val p=assess(59,57);assertEquals(2L,p.spanMinutes);assertFalse(p.covered);assertFalse(p.fresh);assertEquals(" (stale)",p.qualifier)}
    @Test fun enoughDistributed(){val p=assess(45,41,37,33,29,25,21,17,13,9,5,1);assertTrue(p.adequate)}
    @Test fun clusteredWithGap(){val p=assess(59,58,57,56,55,5,4,3,2,1);assertFalse(p.covered);assertEquals(" (sparse)",p.qualifier)}
    @Test fun exactlyTenMinutesStale()=assertFalse(assess(10).fresh)
    @Test fun oneFreshSparse()=assertEquals(" (sparse)",assess(1).qualifier)
    @Test fun invalidWindowIgnored()=assertEquals(0,assess(-1,61).count)
    @Test fun duplicateIgnored()=assertEquals(1,assess(2,2).count)
    @Test fun emptyCoverage()=assertNull(assess().ageMinutes)
    @Test fun actualFortyMinuteSpan()=assertTrue(assess(45,35,25,15,5).covered)
    @Test fun tooFewSamples()=assertFalse(assess(45,35,25,15,5).adequate)
}
