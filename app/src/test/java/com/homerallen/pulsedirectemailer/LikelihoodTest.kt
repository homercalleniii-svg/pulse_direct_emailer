package com.homerallen.pulsedirectemailer
import org.junit.Assert.assertEquals
import org.junit.Test
class LikelihoodTest {
    private fun p(e: StateEvidence) = StateFusion.likelihood(e).awakePercent
    @Test fun missingIsUnknown() = assertEquals(null,p(StateEvidence()))
    @Test fun inactivityIsUnknown() = assertEquals(null,p(StateEvidence(inactivePhone=true)))
    @Test fun lowPulseIsUnknown() = assertEquals(null,p(StateEvidence(lowerRecentPulse=true)))
    @Test fun manualAwake() = assertEquals(95,p(StateEvidence(manual=true)))
    @Test fun movingPhoneWeakEvidence() = assertEquals(60,p(StateEvidence(phoneMotion=true)))
    @Test fun conflictingSignalsUnknown() = assertEquals(null,p(StateEvidence(recentUnlock=true,sleepClassifierHigh=true)))
    @Test fun strongSleepEstimate() = assertEquals(15,p(StateEvidence(sleepClassifierHigh=true,inactivePhone=true,lowerRecentPulse=true)))
    @Test fun movementPreventsSleepGuess() = assertEquals(null,p(StateEvidence(sleepClassifierHigh=true,inactivePhone=true,lowerRecentPulse=true,phoneMotion=true)))
    @Test fun weakerSleepEstimate() = assertEquals(30,p(StateEvidence(sleepClassifierHigh=true,inactivePhone=true)))
    @Test fun labelIsQualified() = assertEquals("85% likely asleep (est.)",Likelihood(15,"test").label())
}
