package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
import java.time.Instant
import java.time.ZoneId
class SnapshotRulesTest {
    private val now=Instant.parse("2026-12-14T18:48:00Z")
    private val zone=ZoneId.of("America/New_York")
    private val report=HudReport("1 pulse","Pulse: 89 bpm\nAwake: true (99% est.)\nEnergy Level (est. low confidence): 76/100\nWeight: 150.0 lbs\nStatus: Swimming\nNotes: SECRET_JOURNAL\nBCC: secret@example.com")
    private fun card(vararg fields:SnapshotField)=SnapshotRules.create(report,fields.toSet(),now,zone)
    @Test fun noFieldsDefault(){val s=card();assertTrue(s.items.isEmpty());assertFalse(s.text().contains("89 bpm"));assertFalse(s.text().contains("150.0"))}
    @Test fun oneFieldOnly(){val s=card(SnapshotField.PULSE);assertEquals(1,s.items.size);assertTrue(s.text().contains("89 bpm"));assertFalse(s.text().contains("76/100"))}
    @Test fun allFiveAvailable(){assertEquals(5,SnapshotRules.available(report).size)}
    @Test fun noJournalLeak(){assertFalse(card(*SnapshotField.entries.toTypedArray()).text().contains("SECRET_JOURNAL"))}
    @Test fun noRecipientLeak(){assertFalse(card(*SnapshotField.entries.toTypedArray()).text().contains("secret@example.com"))}
    @Test fun noUnavailableField(){assertTrue(SnapshotRules.create(HudReport("1 pulse",""),setOf(SnapshotField.PULSE),now,zone).items.isEmpty())}
    @Test fun energyConfidenceRetained(){assertTrue(card(SnapshotField.ENERGY).text().contains("low confidence"))}
    @Test fun awakeEstimateRetained(){assertTrue(card(SnapshotField.AWAKE).text().contains("99% est."))}
    @Test fun weightExplicit(){assertTrue(card(SnapshotField.WEIGHT).text().contains("150.0 lbs"))}
    @Test fun statusExplicit(){assertTrue(card(SnapshotField.STATUS).text().contains("Swimming"))}
    @Test fun deterministicOrder(){assertEquals(listOf(SnapshotField.PULSE,SnapshotField.STATUS),card(SnapshotField.STATUS,SnapshotField.PULSE).items.map{it.field})}
    @Test fun usesLocalDate(){assertEquals("Dec 14, 2026",card().date)}
    @Test fun midnightLocalDate(){assertEquals("Dec 13, 2026",SnapshotRules.create(report,emptySet(),Instant.parse("2026-12-14T02:00:00Z"),zone).date)}
    @Test fun noMedicalClaim(){assertTrue(card().text().contains("not a medical assessment"))}
}
