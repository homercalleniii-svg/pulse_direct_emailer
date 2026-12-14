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
    val lowerRecentPulse: Boolean = false,
    val phoneMotion: Boolean = false,
    val interactiveUnlocked: Boolean = false
)
data class Likelihood(val awakePercent: Int?, val reason: String) {
    fun label(): String {
        val a = awakePercent ?: return "Sleep/wake unknown"
        return if (a > 50) "$a% likely awake (est.)" else "${100-a}% likely asleep (est.)"
    }
}
object StateFusion {
    // Ordinal engineering scores only; not calibrated against ground truth.
    fun likelihood(e: StateEvidence): Likelihood {
        if (e.manual) return Likelihood(95, "Direct manual interaction")
        if (e.reportedStage == "conflicting") return Likelihood(null,"Conflicting wearable stages")
        val wa = e.reportedStage.startsWith("awake")
        val ws = e.reportedStage.startsWith("asleep")
        val active = e.recentUnlock || e.recentSteps
        if ((ws && (active || e.sleepClassifierLow || e.phoneMotion || e.interactiveUnlocked)) ||
            (wa && e.sleepClassifierHigh && !active) ||
            (active && e.sleepClassifierHigh))
            return Likelihood(null, "Conflicting evidence")
        if (wa) return Likelihood(if (active) 95 else 90, "Wearable-reported awake stage")
        if (ws) return Likelihood(if (e.sleepClassifierHigh && e.inactivePhone) 5 else 10, "Wearable-reported sleep stage")
        if (e.recentUnlock) return Likelihood(if (e.recentSteps || e.sleepClassifierLow) 95 else 90, "Recent phone unlock")
        if (e.recentSteps) return Likelihood(if (e.sleepClassifierLow) 85 else 75, "Recent walking")
        if ((e.phoneMotion || e.interactiveUnlocked) && e.sleepClassifierHigh) return Likelihood(null, "Phone activity conflicts with sleep classifier")
        if (e.sleepClassifierHigh && e.inactivePhone && e.lowerRecentPulse)
            return Likelihood(15, "Consistent classifier, prolonged phone inactivity and reduced pulse")
        if (e.sleepClassifierHigh && e.inactivePhone)
            return Likelihood(30, "Classifier and inactivity; incomplete physiological corroboration")
        if (e.sleepClassifierLow && e.phoneMotion) return Likelihood(80, "Classifier and phone motion (related signals)")
        if (e.sleepClassifierLow && !e.inactivePhone) return Likelihood(65, "Classifier suggests wakefulness")
        if (e.phoneMotion) return Likelihood(60, "Phone movement only; not necessarily personal activity")
        if (e.interactiveUnlocked) return Likelihood(60, "Interactive unlocked screen; user presence uncertain")
        return Likelihood(null, "Insufficient evidence")
    }
    fun evaluate(e: StateEvidence): String {
        if (e.manual) return "awake — detected"
        if (e.reportedStage == "conflicting") return "unknown — conflicting signals"
        val active = e.recentUnlock || e.recentSteps
        val stageAwake = e.reportedStage.startsWith("awake")
        val stageAsleep = e.reportedStage.startsWith("asleep")
        if (stageAsleep && (active || e.sleepClassifierLow || e.phoneMotion || e.interactiveUnlocked)) return "unknown — conflicting signals"
        if (stageAwake && e.sleepClassifierHigh && !active) return "unknown — conflicting signals"
        if (stageAsleep) return "asleep — wearable reported"
        if (stageAwake) return "awake — wearable reported"
        if ((active || e.phoneMotion || e.interactiveUnlocked) && e.sleepClassifierHigh) return "unknown — conflicting signals"
        if (e.recentUnlock) return "awake — detected"
        if (e.recentSteps) return "awake — estimated"
        if (e.sleepClassifierHigh && e.inactivePhone && e.lowerRecentPulse) return "asleep — estimated"
        if (e.sleepClassifierHigh && e.inactivePhone) return "asleep — estimated"
        if (e.sleepClassifierLow && !e.inactivePhone || e.phoneMotion || e.interactiveUnlocked) return "awake — estimated"
        return "unknown"
    }
}
