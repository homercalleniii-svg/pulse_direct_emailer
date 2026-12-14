package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
class LabRulesTest {
    private val now=Instant.parse("2026-12-14T18:48:00Z")
    private val zone=ZoneId.of("America/New_York")
    @Test fun allOfflineChecks(){val r=LabRules.run(now,zone);assertEquals(17,r.size);assertTrue(r.filterNot{it.passed}.joinToString{it.name},r.all{it.passed})}
    @Test fun empty(){assertFalse(LabRules.report(LabScenario.EMPTY,now,zone).hasContent)}
    @Test fun stale(){assertFalse(LabRules.report(LabScenario.STALE,now,zone).hasContent)}
    @Test fun conflict(){assertFalse(LabRules.report(LabScenario.CONFLICT,now,zone).body.contains("Awake:"))}
    @Test fun syntheticSmtpNoMetrics(){assertTrue(LabRules.SMTP_SUBJECT.startsWith("[PULSE LAB]"));assertFalse(LabRules.SMTP_BODY.contains("Pulse:"))}
    @Test fun syntheticCardLabel(){val s=SnapshotRules.create(LabRules.report(LabScenario.RESTED,now,zone),setOf(SnapshotField.PULSE),now,zone).copy(synthetic=true);assertTrue(s.text().startsWith("PULSE LAB"))}
    @Test fun journalPrivacy(){assertFalse(LabRules.report(LabScenario.JOURNAL,now,zone).body.contains("PRIVATE LAB NOTE"))}
    @Test fun allScenariosRender(){for(s in LabScenario.entries)assertEquals("1 pulse",LabRules.report(s,now,zone).subject)}
}
