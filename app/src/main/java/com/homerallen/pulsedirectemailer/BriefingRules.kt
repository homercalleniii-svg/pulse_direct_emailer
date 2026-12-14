package com.homerallen.pulsedirectemailer
object BriefingRules {
    const val FRESH_MS=10*60_000L
    fun fresh(timestamp:Long?,now:Long)=timestamp!=null && timestamp>0L && now-timestamp in 0L until FRESH_MS
    fun missing(s:PulseSummary,now:Long):List<String> = buildList {
        if(s.avgBpm==null) add("pulse") else if(s.pulseCoverage?.fresh!=true || !fresh(s.latestHeart?.time?:runCatching{java.time.Instant.parse(s.latestSampleIso).toEpochMilli()}.getOrNull(),now))add("fresh pulse")
        if(s.avgSpo2==null) add("SpO2") else if(!fresh(s.oxygenLatestWall,now))add("fresh SpO2")
        if(s.likelihood.awakePercent==null || !fresh(s.stateObservedWall,now))add("sleep/wake")
    }
    fun budget(launched:Boolean,requested:Long,now:Long):Long =
        if(!launched)MetricPollRules.WINDOW_MS else (ManualSyncRules.SYNC_MS-(now-requested).coerceAtLeast(0L)).coerceIn(0L,ManualSyncRules.SYNC_MS)
}
