package com.homerallen.pulsedirectemailer

import org.junit.Assert.*
import org.junit.Test

class AccountabilityRulesTest {
    private val data = listOf(
        AccountabilityValue(AccountabilityField.PULSE, "78 bpm"),
        AccountabilityValue(AccountabilityField.WEIGHT, "150 lb"),
        AccountabilityValue(AccountabilityField.MEDICATION, "Medication recorded"),
        AccountabilityValue(AccountabilityField.ENERGY, "72/100", estimated = true, confidencePercent = 80)
    )
    private val partner = AccountabilityPermission(true, setOf(AccountabilityField.PULSE, AccountabilityField.ENERGY))
    private val coach = AccountabilityPermission(true, setOf(AccountabilityField.WEIGHT))

    @Test fun noCollectionConsentMeansNoSharing() {
        assertTrue(AccountabilityRules.visible(false, partner, data).isEmpty())
    }
    @Test fun noRecipientConsentMeansNoSharing() {
        assertTrue(AccountabilityRules.visible(true, partner.copy(consented = false), data).isEmpty())
    }
    @Test fun absentProfileMeansNoSharing() {
        assertTrue(AccountabilityRules.visible(true, null, data).isEmpty())
    }
    @Test fun emptyMaskMeansNoSharing() {
        assertTrue(AccountabilityRules.visible(true, AccountabilityPermission(true), data).isEmpty())
    }
    @Test fun differentRecipientsReceiveDifferentFields() {
        assertEquals(listOf(AccountabilityField.PULSE, AccountabilityField.ENERGY),
            AccountabilityRules.visible(true, partner, data).map { it.field })
        assertEquals(listOf(AccountabilityField.WEIGHT),
            AccountabilityRules.visible(true, coach, data).map { it.field })
    }
    @Test fun medicationRequiresExplicitSelection() {
        assertFalse(AccountabilityRules.visible(true, partner, data).any { it.field == AccountabilityField.MEDICATION })
        assertEquals(listOf(AccountabilityField.MEDICATION),
            AccountabilityRules.visible(true, AccountabilityPermission(true, setOf(AccountabilityField.MEDICATION)), data).map { it.field })
    }
    @Test fun missingAndCoinFlipEstimatesAreOmitted() {
        val p = AccountabilityPermission(true, setOf(AccountabilityField.ENERGY))
        for (confidence in listOf(null, -1, 0, 49, 50, 101)) {
            assertTrue(AccountabilityRules.visible(true, p,
                listOf(AccountabilityValue(AccountabilityField.ENERGY, "72/100", true, confidence))).isEmpty())
        }
        assertTrue(AccountabilityRules.visible(true, p,
            listOf(AccountabilityValue(AccountabilityField.ENERGY, "  ", true, 80))).isEmpty())
    }
    @Test fun selfReportDoesNotNeedInventedProbability() {
        val p = AccountabilityPermission(true, setOf(AccountabilityField.CHECK_IN))
        assertEquals(1, AccountabilityRules.visible(true, p,
            listOf(AccountabilityValue(AccountabilityField.CHECK_IN, "Self-reported: steady"))).size)
    }
    @Test fun rejectedStaleDataDoesNotAppear() {
        assertTrue(AccountabilityRules.visible(true, partner,
            listOf(AccountabilityValue(AccountabilityField.PULSE, "78 bpm", usable = false))).isEmpty())
    }
}
