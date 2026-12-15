package com.homerallen.pulsedirectemailer

enum class AccountabilityField {
    PULSE, AWAKE, ENERGY, WEIGHT, HYDRATION, MEDICATION, FOOD, WORKOUT, CHECK_IN, STATUS, JOURNAL
}

data class AccountabilityPermission(
    val consented: Boolean = false,
    val fields: Set<AccountabilityField> = emptySet()
)

data class AccountabilityValue(
    val field: AccountabilityField,
    val text: String,
    val estimated: Boolean = false,
    val confidencePercent: Int? = null,
    val usable: Boolean = true
)

object AccountabilityRules {
    // Pure policy layer. Caller must provide validated consent, provenance, and freshness.
    // Only pass a confidence percentage when there is an appropriate basis for it.
    // UI, storage, transport and retry integration are separate requirements.
    fun visible(
        collectionConsented: Boolean,
        permission: AccountabilityPermission?,
        values: List<AccountabilityValue>
    ): List<AccountabilityValue> {
        if (!collectionConsented || permission?.consented != true) return emptyList()
        return values.filter { value ->
            value.field in permission.fields &&
                value.usable &&
                value.text.isNotBlank() &&
                (!value.estimated || (value.confidencePercent?.let { it in 51..100 } == true))
        }
    }
}
