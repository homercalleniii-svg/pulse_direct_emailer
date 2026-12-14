package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class TimestampedTextTest {
    private val now=Instant.parse("2026-12-14T18:48:00Z")
    private val wall=now.toEpochMilli()
    private val zone=ZoneId.of("America/New_York")
    private val s=PulseSummary(null,0,"unknown","watch","none","unavailable","")
    private fun report(fields:ManualFields,at:Instant=now,kind:String="Manual")=EmailHud.render(s,"2.0",kind,at,zone,"",manualFields=fields)
    @Test fun localStatusTimestamp(){assertEquals("Status: Swimming (Dec 14, 2026 13:48 EST)",report(ManualFields(status=TimestampedText("Swimming",wall))).body)}
    @Test fun notesTimestamp(){assertEquals("Notes: Felt strong (Dec 14, 2026 13:48 EST)",report(ManualFields(notes=TimestampedText("Felt strong",wall))).body)}
    @Test fun bothIndependentTimes(){val r=report(ManualFields(TimestampedText("Swimming",wall-60000),TimestampedText("Felt strong",wall)));assertTrue(r.body.contains("13:47 EST"));assertTrue(r.body.contains("13:48 EST"));assertEquals(2,r.body.lines().size)}
    @Test fun emptyBothOmitted(){assertFalse(report(ManualFields()).hasContent)}
    @Test fun blankNotesOmitted(){assertEquals("",report(ManualFields(notes=TimestampedText("  ",wall))).body)}
    @Test fun blankStatusOmitted(){assertEquals("",report(ManualFields(status=TimestampedText("",wall))).body)}
    @Test fun legacyStatusNoInventedTime(){assertEquals("Status: Swimming",report(ManualFields(status=TimestampedText("Swimming"))).body)}
    @Test fun futureTimestampOmitted(){assertEquals("Notes: Test",report(ManualFields(notes=TimestampedText("Test",wall+1))).body)}
    @Test fun sameAppliedTimeLaterReport(){val fields=ManualFields(notes=TimestampedText("Test",wall));assertEquals(report(fields).body,report(fields,now.plusSeconds(86400)).body)}
    @Test fun allReportKinds(){val fields=ManualFields(TimestampedText("Swimming",wall),TimestampedText("Test",wall));for(kind in listOf("Manual","Scheduled","Sleep alert"))assertEquals(report(fields).body,report(fields,kind=kind).body)}
    @Test fun notesLength(){assertNotNull(TimestampedTextRules.normalizeNotes("x".repeat(500)));assertNull(TimestampedTextRules.normalizeNotes("x".repeat(501)))}
    @Test fun notesInjection(){assertNull(TimestampedTextRules.normalizeNotes("Test\nAwake: false"));assertNull(TimestampedTextRules.normalizeNotes("x\r"));assertNull(TimestampedTextRules.normalizeNotes("x\u2028y"))}
    @Test fun notesTrim(){assertEquals("Felt strong",TimestampedTextRules.normalizeNotes("  Felt strong  "))}
    @Test fun invalidNotesNeverRelayed(){assertFalse(report(ManualFields(notes=TimestampedText("x\nStatus: false",wall))).hasContent)}
    @Test fun notesOnlyCanSend(){assertTrue(report(ManualFields(notes=TimestampedText("Test",wall))).hasContent)}
}
