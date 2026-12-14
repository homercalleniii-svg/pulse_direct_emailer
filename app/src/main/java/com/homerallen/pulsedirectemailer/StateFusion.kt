package com.homerallen.pulsedirectemailer

// Conservative heuristics, not validated clinical probabilities.
data class StateEvidence(
    val manual: Boolean = false,
    val reportedStage: String = "unknown",
    val recentUnlock: Boolean = false,
    val inactivePhone: Boolean = false,
    val recentSteps: Boolean = false,
    val sleepClassifierHigh: Boolean = false,
    val sleepClassifierLow: Boolean = false,
    val lowerRecentPulse: Boolean = false
)
object StateFusion {
    fun evaluate(e: StateEvidence): String {
        if (e.manual) return "awake — detected"
        val active = e.recentUnlock || e.recentSteps
        val stageAwake = e.reportedStage.startsWith("awake")
        val stageAsleep = e.reportedStage.startsWith("asleep")
        if (stageAsleep && (active || e.sleepClassifierLow)) return "unknown — conflicting signals"
        if (stageAwake && e.sleepClassifierHigh && !active) return "unknown — conflicting signals"
        if (stageAsleep) return "asleep — wearable reported"
        if (stageAwake) return "awake — wearable reported"
        if (active && e.sleepClassifierHigh) return "unknown — conflicting signals"
        if (e.recentUnlock) return "awake — detected"
        if (e.recentSteps) return "awake — estimated"
        if (e.sleepClassifierHigh && e.inactivePhone && e.lowerRecentPulse) return "asleep — estimated"
        if (e.sleepClassifierLow && !e.inactivePhone) return "awake — estimated"
        return "unknown"
    }
}
