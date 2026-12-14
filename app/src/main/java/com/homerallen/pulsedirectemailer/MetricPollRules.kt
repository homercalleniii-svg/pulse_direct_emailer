package com.homerallen.pulsedirectemailer
object MetricPollRules {
    const val WINDOW_MS=15_000L
    const val INTERVAL_MS=3_000L
    const val QUERY_TIMEOUT_MS=5_000L
    fun missing(pulsePresent:Boolean,pulseFresh:Boolean,oxygenPresent:Boolean,stateKnown:Boolean):List<String> = buildList {
        if(!pulsePresent) add("pulse") else if(!pulseFresh) add("fresh pulse")
        if(!oxygenPresent) add("SpO2")
        if(!stateKnown) add("sleep/wake")
    }
    fun continuePolling(elapsed:Long,missing:List<String>):Boolean=elapsed in 0L until WINDOW_MS && missing.isNotEmpty()
    fun nextDelay(elapsed:Long):Long=(WINDOW_MS-elapsed).coerceIn(0L,INTERVAL_MS)
}
