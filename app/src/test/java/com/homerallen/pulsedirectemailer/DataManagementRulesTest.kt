package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class DataManagementRulesTest {
    private val original=EnergyCheckIn(1000L,5,5,5,5,5)
    private val note=JournalEntry("a","Original",1000L,true)
    @Test fun todayAccepted(){assertTrue(DataManagementRules.validWeightDay("2026-12-14","2026-12-14"))}
    @Test fun pastAccepted(){assertTrue(DataManagementRules.validWeightDay("2025-12-14","2026-12-14"))}
    @Test fun futureRejected(){assertFalse(DataManagementRules.validWeightDay("2026-12-15","2026-12-14"))}
    @Test fun invalidCalendarDate(){assertFalse(DataManagementRules.validWeightDay("2026-02-30","2026-12-14"))}
    @Test fun invalidKey(){assertFalse(DataManagementRules.validWeightDay("manual_status","2026-12-14"))}
    @Test fun correctCheckInKeepsTime(){val c=DataManagementRules.correctedCheckIn(original,listOf(8,7,2,4,9))!!;assertEquals(1000L,c.time);assertEquals(8,c.energy)}
    @Test fun invalidCheckInRejected(){assertNull(DataManagementRules.correctedCheckIn(original,listOf(11,7,2,4,9)))}
    @Test fun incompleteCheckInRejected(){assertNull(DataManagementRules.correctedCheckIn(original,listOf(1,2)))}
    @Test fun journalEditKeepsOriginalTime(){val e=JournalRules.update(listOf(note),"a","Corrected",2000L)!!.single();assertEquals(1000L,e.appliedAt);assertEquals(2000L,e.editedAt);assertEquals("Corrected",e.text)}
    @Test fun journalEditPreservesSharing(){assertFalse(JournalRules.update(listOf(note.copy(included=false)),"a","New",2000L)!!.single().included)}
    @Test fun journalEditMissingId(){assertNull(JournalRules.update(listOf(note),"b","New",2000L))}
    @Test fun journalEditBlankRejected(){assertNull(JournalRules.update(listOf(note),"a"," ",2000L))}
    @Test fun journalEditBackdateRejected(){assertNull(JournalRules.update(listOf(note),"a","New",999L))}
    @Test fun journalNoopDoesNotChangeTimestamp(){assertEquals(listOf(note),JournalRules.update(listOf(note),"a","Original",2000L))}
    @Test fun reportShowsEdit(){val e=JournalRules.update(listOf(note),"a","Corrected",2000L)!!;assertTrue(JournalRules.reportLines(e,3000L,java.time.ZoneId.of("UTC")).single().contains("[edited "))}
    @Test fun editedTimestampMustBeValid(){assertFalse(JournalRules.valid(note.copy(editedAt=999L)))}
}
