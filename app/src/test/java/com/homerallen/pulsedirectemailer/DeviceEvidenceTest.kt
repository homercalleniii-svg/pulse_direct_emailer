package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class DeviceEvidenceTest {
    @Test fun unlockedScreenWeakAwake() = assertEquals(60,StateFusion.likelihood(StateEvidence(interactiveUnlocked=true)).awakePercent)
    @Test fun screenConflictsWithClassifier() = assertNull(StateFusion.likelihood(StateEvidence(interactiveUnlocked=true,sleepClassifierHigh=true)).awakePercent)
    @Test fun screenConflictsWithWearable() = assertNull(StateFusion.likelihood(StateEvidence(interactiveUnlocked=true,reportedStage="asleep")).awakePercent)
    @Test fun manualOverridesClassifier() = assertEquals(95,StateFusion.likelihood(StateEvidence(manual=true,sleepClassifierHigh=true,phoneMotion=true)).awakePercent)
}
