package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.assertEquals
class StateFusionTest {
    @Test fun noEvidence() = assertEquals("unknown", StateFusion.evaluate(StateEvidence()))
    @Test fun inactiveIsNotSleep() = assertEquals("unknown", StateFusion.evaluate(StateEvidence(inactivePhone=true)))
    @Test fun pulseIsNotSleep() = assertEquals("unknown", StateFusion.evaluate(StateEvidence(lowerRecentPulse=true)))
    @Test fun manualWins() = assertEquals("awake — detected", StateFusion.evaluate(StateEvidence(manual=true, reportedStage="asleep — confirmed")))
    @Test fun recentUnlock() = assertEquals("awake — detected", StateFusion.evaluate(StateEvidence(recentUnlock=true)))
    @Test fun conflict() = assertEquals("unknown — conflicting signals", StateFusion.evaluate(StateEvidence(reportedStage="asleep — confirmed",recentSteps=true)))
    @Test fun sleepEstimateNeedsAll() = assertEquals("asleep — estimated", StateFusion.evaluate(StateEvidence(sleepClassifierHigh=true,inactivePhone=true,lowerRecentPulse=true)))
    @Test fun noPulseWeakerSleepEstimate() = assertEquals("asleep — estimated", StateFusion.evaluate(StateEvidence(sleepClassifierHigh=true,inactivePhone=true)))
    @Test fun contradictoryClassifier() = assertEquals("unknown — conflicting signals", StateFusion.evaluate(StateEvidence(recentUnlock=true,sleepClassifierHigh=true)))
    @Test fun reportedSleep() = assertEquals("asleep — wearable reported", StateFusion.evaluate(StateEvidence(reportedStage="asleep — confirmed")))
}
