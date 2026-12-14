package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
class AuditTest {
    @Test fun movementContradictsWearableSleep() = assertNull(StateFusion.likelihood(StateEvidence(reportedStage="asleep",phoneMotion=true)).awakePercent)
    @Test fun conflictingWearableRecords() = assertNull(StateFusion.likelihood(StateEvidence(reportedStage="conflicting")).awakePercent)
    @Test fun scheduleSortAndDedup() = assertEquals("06:01, 22:01",PulseSchedule.parseTimes("22:01, 06:01, 6:01")!!.joinToString(", "))
    @Test fun invalidSchedule() = assertNull(PulseSchedule.parseTimes("24:00"))
    @Test fun emptySchedule() = assertNull(PulseSchedule.parseTimes(""))
    @Test fun invalidMinutes() = assertNull(PulseSchedule.parseTimes("02:60"))
}
