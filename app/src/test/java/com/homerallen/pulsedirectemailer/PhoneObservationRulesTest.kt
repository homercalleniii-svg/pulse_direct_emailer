package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class PhoneObservationRulesTest {
    private val old=Likelihood(10,"Wearable sleep")
    private val good=PhoneObservation(100000,115000,110000,true,true)
    @Test fun freshUnlockedInteraction(){assertTrue(good.strongWake);assertEquals(99,PhoneObservationRules.apply(old,good).awakePercent)}
    @Test fun unlockedAloneNotProof(){assertEquals(old,PhoneObservationRules.apply(old,good.copy(interactionWall=0)))}
    @Test fun staleEventRejected(){assertFalse(good.copy(interactionWall=99999).strongWake)}
    @Test fun futureEventRejected(){assertFalse(good.copy(interactionWall=115001).strongWake)}
    @Test fun relockedNotCurrentWake(){val o=good.copy(unlockedAtEnd=false);assertFalse(o.strongWake);assertTrue(o.activeInteraction);assertEquals(old,PhoneObservationRules.apply(old,o))}
    @Test fun incompleteWindowNotProof(){assertFalse(good.copy(completed=false).activeInteraction)}
    @Test fun noEventDoesNotImplySleep(){val awake=Likelihood(95,"Manual");assertEquals(awake,PhoneObservationRules.apply(awake,good.copy(interactionWall=0)))}
    @Test fun durationConstant(){assertEquals(15000L,PhoneObservationRules.WINDOW_MS)}
}
