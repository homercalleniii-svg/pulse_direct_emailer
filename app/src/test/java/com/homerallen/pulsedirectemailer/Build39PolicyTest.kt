package com.homerallen.pulsedirectemailer

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class Build39PolicyTest {
    @Test fun hydrationDefaultsAndCustomTargets() {
        val standard = HydrationSettings()
        assertEquals(237, standard.glassMl)
        assertEquals(1896, standard.targetMl)
        assertEquals(1500L, Build39Policy.waterTotal(listOf(500, 1000)))
        assertTrue(HydrationSettings(350, 2100).valid())
        assertFalse(HydrationSettings(0, 2100).valid())
    }
    @Test fun rejectInvalidWaterVolumes() {
        assertNull(Build39Policy.waterTotal(listOf(250, -1)))
    }
    @Test fun pauseAndRevocationBlockDispatch() {
        assertEquals(DispatchDecision.HOLD, Build39Policy.dispatch(true, true, true, false, 0, 1, 100))
        assertEquals(DispatchDecision.CANCEL, Build39Policy.dispatch(false, false, true, false, 0, 1, 100))
    }
    @Test fun offlineWaitsAndExpiredRequiresReview() {
        assertEquals(DispatchDecision.HOLD, Build39Policy.dispatch(false, true, false, false, 0, 10, 100))
        assertEquals(DispatchDecision.EXPIRED, Build39Policy.dispatch(false, true, true, false, 0, 100, 100))
    }
    @Test fun eligibleQueueKeepsEveryDistinctHistoricalBriefing() {
        val queue = listOf(QueuedBriefingKey("b", "r", 20), QueuedBriefingKey("a", "r", 10), QueuedBriefingKey("a", "r", 10))
        assertEquals(listOf("a", "b"), Build39Policy.ordered(queue).map { it.id })
    }
    @Test fun noAutomaticCatchupDuringPrivacyPause() {
        assertEquals(DispatchDecision.REVIEW, Build39Policy.dispatch(false, true, true, true, 0, 1, 100))
    }
    @Test fun dayUsesSelectedTimeZone() {
        val time = Instant.parse("2026-12-15T02:00:00Z").toEpochMilli()
        assertEquals("2026-12-14", Build39Policy.localDay(time, ZoneId.of("America/New_York")))
    }
}
