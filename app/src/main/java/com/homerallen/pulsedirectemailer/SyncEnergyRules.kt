package com.homerallen.pulsedirectemailer
object SyncEnergyRules {
    const val GARMIN_SETTLE_MS=10_000L
    fun ready(coreFresh:Boolean,recovery:RecoverySnapshot?,elapsed:Long,minimum:Long,reads:Int):Boolean =
        coreFresh&&recovery?.energy!=null&&elapsed>=minimum&&(!recovery.evidence.startsWith("Low confidence")||reads>=2)
}
