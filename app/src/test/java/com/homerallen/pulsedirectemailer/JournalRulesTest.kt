package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class JournalRulesTest {
    private val now=Instant.parse("2026-12-14T18:48:00Z")
    private val wall=now.toEpochMilli()
    private val zone=ZoneId.of("America/New_York")
    private val first=JournalEntry("one","Swimming",wall-60000)
    private val second=JournalEntry("two","Felt strong",wall)
    private val entries=listOf(first,second)
    private val s=PulseSummary(null,0,"unknown","watch","none","unavailable","")
    @Test fun appendKeepsEarlierEntries(){assertEquals(entries,JournalRules.append(listOf(first),second.text,wall,second.id))}
    @Test fun repeatedTextSeparateEntries(){assertEquals(2,JournalRules.append(listOf(first),first.text,wall,"different")!!.size)}
    @Test fun timestampNotOverwritten(){assertEquals(first.appliedAt,JournalRules.append(listOf(first),"New",wall,"new")!!.first().appliedAt)}
    @Test fun blankRejected(){assertNull(JournalRules.append(entries,"  ",wall,"new"))}
    @Test fun invalidRejected(){assertNull(JournalRules.append(entries,"x\ny",wall,"new"))}
    @Test fun duplicateIdRejected(){assertNull(JournalRules.append(entries,"New",wall,"one"))}
    @Test fun nonpositiveTimeRejected(){assertNull(JournalRules.append(entries,"New",0,"new"))}
    @Test fun maximumNoEviction(){val full=(1..JournalRules.MAX_ENTRIES).map{JournalEntry(it.toString(),"Note",wall)};assertNull(JournalRules.append(full,"Another",wall,"new"));assertEquals(200,full.size)}
    @Test fun localOnlyByChoice(){assertFalse(JournalRules.append(emptyList(),"Private",wall,"p",false)!!.single().included)}
    @Test fun archiveRetainsEntry(){val e=JournalRules.include(entries,"one",false)!!;assertEquals(2,e.size);assertFalse(e.first().included);assertEquals(first.appliedAt,e.first().appliedAt)}
    @Test fun restoreSharing(){assertEquals(entries,JournalRules.include(JournalRules.include(entries,"one",false)!!,"one",true))}
    @Test fun missingEntryRejected(){assertNull(JournalRules.include(entries,"missing",true));assertNull(JournalRules.remove(entries,"missing"))}
    @Test fun deleteOne(){assertEquals(listOf(second),JournalRules.remove(entries,"one"))}
    @Test fun legacyPreservesTextAndTime(){val e=JournalRules.legacy(TimestampedText(first.text,first.appliedAt)).single();assertEquals(first.text,e.text);assertEquals(first.appliedAt,e.appliedAt);assertTrue(e.included)}
    @Test fun legacyUnknownTime(){assertNull(JournalRules.legacy(TimestampedText("Old")).single().appliedAt)}
    @Test fun legacyEmpty(){assertTrue(JournalRules.legacy(TimestampedText(" ")).isEmpty());assertTrue(JournalRules.legacy(null).isEmpty())}
    @Test fun reportIncludesEachTimestamp(){val lines=JournalRules.reportLines(entries,wall,zone);assertEquals(listOf("Notes: Swimming (Dec 14, 2026 13:47 EST)","Notes: Felt strong (Dec 14, 2026 13:48 EST)"),lines)}
    @Test fun localOnlyNeverRelayed(){assertEquals(1,JournalRules.reportLines(listOf(first.copy(included=false),second),wall,zone).size)}
    @Test fun invalidEntryNeverRelayed(){assertTrue(JournalRules.reportLines(listOf(first.copy(text="x\ny")),wall,zone).isEmpty())}
    @Test fun notesOnlyReport(){val r=EmailHud.render(s,"3.0","Scheduled",now,zone,"",manualFields=ManualFields(journal=entries));assertTrue(r.hasContent);assertEquals(2,r.body.lines().size);assertEquals("1 pulse",r.subject)}
    @Test fun allPrivateNoEmail(){val r=EmailHud.render(s,"3.0","Manual",now,zone,"",manualFields=ManualFields(journal=entries.map{it.copy(included=false)}));assertFalse(r.hasContent)}
    @Test fun noTimestampRewritingOnLaterEmail(){assertEquals(JournalRules.reportLines(entries,wall,zone),JournalRules.reportLines(entries,wall+86400000,zone))}
}
