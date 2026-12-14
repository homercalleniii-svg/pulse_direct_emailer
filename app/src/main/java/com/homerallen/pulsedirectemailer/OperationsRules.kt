package com.homerallen.pulsedirectemailer
object OperationsRules {
    fun alarmStatus(enabled:Boolean,slot:Long,now:Long):String=when {
        !enabled -> "OFF"
        slot<=0 -> "ENABLED — no recorded alarm registration"
        slot<=now -> "DUE / DELAYED — awaiting background trigger"
        else -> "ARMED — alarm registration recorded"
    }
    fun heartbeatStatus(enabled:Boolean,completed:Long,now:Long):String=when {
        !enabled -> "OFF"
        completed<=0 -> "Waiting for first completed observation"
        completed>now -> "Clock changed — awaiting new observation"
        now-completed>25*60_000L -> "Delayed — last observation over 25 min ago"
        else -> "Recent completed observation"
    }
}
