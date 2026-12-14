package com.homerallen.pulsedirectemailer
object ManualSyncRules {
    const val SYNC_MS=120_000L
    const val MAX_AGE_MS=30*60_000L
    fun delayMs(enabled:Boolean,launched:Boolean):Long=if(enabled&&launched)SYNC_MS else 0L
    fun current(active:String?,token:String,requested:Long,now:Long):Boolean =
        token.isNotBlank() && active==token && requested>0 && now-requested in 0L..MAX_AGE_MS
    fun manualEvidence(delayMs:Long,requested:Long,now:Long):Boolean =
        delayMs==0L && requested>0 && now-requested in 0L..30_000L
}
