package com.homerallen.pulsedirectemailer
import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import kotlin.math.roundToInt

object MetricHistory {
    private class Db(c:Context):SQLiteOpenHelper(c,"pulse_metrics.db",null,2) {
        override fun onCreate(db:SQLiteDatabase) {
            db.execSQL("CREATE TABLE metrics(metric TEXT NOT NULL, ts INTEGER NOT NULL, value REAL NOT NULL, source TEXT NOT NULL, PRIMARY KEY(metric,ts,source))")
            db.execSQL("CREATE INDEX metric_time ON metrics(ts)")
            createLog(db)
        }
        private fun createLog(db:SQLiteDatabase){db.execSQL("CREATE TABLE IF NOT EXISTS observations(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, kind TEXT NOT NULL, payload TEXT NOT NULL)");db.execSQL("CREATE INDEX IF NOT EXISTS observations_time ON observations(ts)")}
        override fun onUpgrade(db:SQLiteDatabase,old:Int,new:Int) {if(old<2)createLog(db)}
    }
    @Volatile private var instance:Db?=null
    @Synchronized private fun db(c:Context):Db=instance?:Db(c.applicationContext).also{instance=it}
    @Synchronized fun save(c:Context,points:Collection<MetricPoint>) {
        val now=System.currentTimeMillis()
        try {
            val d=db(c).writableDatabase
            d.beginTransaction()
            try {
                points.filter{MetricHistoryRules.valid(it)&&it.time in (now-MetricHistoryRules.RETENTION)..now}.forEach { p->
                    val v=ContentValues().apply{put("metric",p.metric);put("ts",p.time);put("value",p.value);put("source",p.source)}
                    d.insertWithOnConflict("metrics",null,v,SQLiteDatabase.CONFLICT_REPLACE)
                }
                d.delete("metrics","ts < ?",arrayOf((now-MetricHistoryRules.RETENTION).toString()))
                d.delete("observations","ts < ?",arrayOf((now-MetricHistoryRules.RETENTION).toString()))
                d.setTransactionSuccessful()
            } finally {d.endTransaction()}
        } catch(_:Exception) {android.util.Log.w("PulseHistory","Metric history write failed")}
    }
    @Synchronized fun history(c:Context,now:Long,lookback:Long=MetricHistoryRules.RETENTION):List<MetricPoint> = try {
        val out=mutableListOf<MetricPoint>()
        db(c).readableDatabase.query("metrics",arrayOf("metric","ts","value","source"),"ts BETWEEN ? AND ?",arrayOf((now-lookback.coerceIn(1L,MetricHistoryRules.RETENTION)).toString(),now.toString()),null,null,"ts").use{cur->
            while(cur.moveToNext())out.add(MetricPoint(cur.getString(0),cur.getLong(1),cur.getDouble(2),cur.getString(3)))
        };out
    } catch(_:Exception){emptyList()}
    fun hour(c:Context,now:Long)=history(c,now,MetricHistoryRules.HOUR)
    @Synchronized fun logSummary(c:Context,s:PulseSummary,kind:String) {
        val now=System.currentTimeMillis()
        try {
            val d=db(c).writableDatabase
            val payload=org.json.JSONObject().apply {
                put("window_end",s.windowEnd?.toString()?:org.json.JSONObject.NULL)
                put("hr_average",s.avgBpm?:org.json.JSONObject.NULL);put("hr_samples",s.sampleCount)
                put("hr_latest",s.latestHeart?.value?:org.json.JSONObject.NULL);put("hr_latest_time",s.latestHeart?.time?:org.json.JSONObject.NULL)
                put("hr_peak",s.peakHeart?:org.json.JSONObject.NULL);put("hr_source",s.historySource?:org.json.JSONObject.NULL)
                put("hr_observed_minutes",s.historyMinutes);put("oxygen_average",s.avgSpo2?:org.json.JSONObject.NULL)
                put("oxygen_samples",s.spo2Count);put("oxygen_latest_time",s.oxygenLatestWall?:org.json.JSONObject.NULL)
                put("state",s.sleepState);put("awake_estimate",s.likelihood.awakePercent?:org.json.JSONObject.NULL)
                put("state_observed",s.stateObservedWall?:org.json.JSONObject.NULL);put("state_reason",s.likelihood.reason)
                s.recovery?.let{r->
                    put("reserve",r.reserve?:org.json.JSONObject.NULL);put("energy",r.energy?:org.json.JSONObject.NULL)
                    put("low_eta_minutes",r.lowEtaMinutes?:org.json.JSONObject.NULL);put("low_beyond_horizon",r.lowBeyondHorizon);put("low_threshold",RecoveryRules.LOW_ENERGY)
                    put("recovery_as_of",r.asOf);put("recovery_evidence",r.evidence);put("steps_since_sleep",r.steps?:org.json.JSONObject.NULL)
                    r.night?.let{n->put("sleep_start",n.start);put("sleep_end",n.end);put("sleep_minutes",n.sleepMinutes?:org.json.JSONObject.NULL);put("sleep_quality",n.quality?:org.json.JSONObject.NULL);put("sleep_efficiency",n.efficiency?:org.json.JSONObject.NULL);put("stage_coverage",n.coverage);put("sleep_source",n.source)}
                    r.hrv?.let{v->put("hrv_rmssd",v.latest);put("hrv_reference",v.reference?:org.json.JSONObject.NULL);put("hrv_source",v.source);put("hrv_time",v.time);put("hrv_baseline_days",v.baselineDays)}
                    r.resting?.let{v->put("resting_hr",v.latest);put("resting_reference",v.reference?:org.json.JSONObject.NULL);put("resting_source",v.source);put("resting_time",v.time);put("resting_baseline_days",v.baselineDays)}
                }
                put("sources",org.json.JSONArray(s.dataOrigins.toList()))
                put("diagnostics",s.diagnostic)
                s.pollStats?.let{put("poll_ms",it.elapsedMs);put("poll_attempts",it.attempts);put("poll_timeouts",it.queryTimeouts);put("missing",org.json.JSONArray(it.missing))}
            }
            val v=ContentValues().apply{put("ts",now);put("kind",kind);put("payload",payload.toString())}
            d.insertOrThrow("observations",null,v)
            d.delete("observations","ts < ?",arrayOf((now-MetricHistoryRules.RETENTION).toString()))
        } catch(_:Exception){android.util.Log.w("PulseHistory","Observation log write failed")}
    }
    // Reuse dated sleep observations if the provider has not yet returned the record.
    @Synchronized fun cachedNight(c:Context,now:Long):NightRecovery?=try {
        var best:NightRecovery?=null
        db(c).readableDatabase.query("observations",arrayOf("payload"),"ts BETWEEN ? AND ?",arrayOf((now-RecoveryRules.HISTORY_MS).toString(),now.toString()),null,null,"ts DESC").use{cur->
            while(cur.moveToNext()) {
                val j=org.json.JSONObject(cur.getString(0))
                if(!j.has("sleep_start")||!j.has("sleep_end"))continue
                fun intOrNull(k:String):Int?=if(j.isNull(k)||!j.has(k))null else j.optInt(k)
                val n=NightRecovery(j.optLong("sleep_start"),j.optLong("sleep_end"),intOrNull("sleep_minutes"),intOrNull("sleep_efficiency"),j.optInt("stage_coverage"),intOrNull("sleep_quality"),j.optString("sleep_source","Cached sleep"))
                best=RecoveryRules.chooseNight(best,n,now)
            }
        }
        best
    }catch(_:Exception){null}
    data class Observation(val id:Long,val time:Long,val kind:String,val payload:String)
    @Synchronized fun observations(c:Context,limit:Int=200):List<Observation> {
        val rows=mutableListOf<Observation>()
        db(c).readableDatabase.query("observations",arrayOf("id","ts","kind","payload"),null,null,null,null,"ts DESC",limit.coerceIn(1,200).toString()).use{cur->
            while(cur.moveToNext())rows.add(Observation(cur.getLong(0),cur.getLong(1),cur.getString(2),cur.getString(3)))
        }
        return rows
    }
    @Synchronized fun deletePoint(c:Context,p:MetricPoint):Boolean=db(c).writableDatabase.delete("metrics","metric = ? AND ts = ? AND source = ?",arrayOf(p.metric,p.time.toString(),p.source))>0
    @Synchronized fun deleteObservation(c:Context,id:Long):Boolean=db(c).writableDatabase.delete("observations","id = ?",arrayOf(id.toString()))>0
    @Synchronized fun clear(c:Context){
        val d=db(c).writableDatabase
        d.beginTransaction()
        try{d.delete("metrics",null,null);d.delete("observations",null,null);d.setTransactionSuccessful()}finally{d.endTransaction()}
    }
    fun enrich(c:Context,s:PulseSummary):PulseSummary {
        val now=s.windowEnd?:Instant.now()
        val points=hour(c,now.toEpochMilli())
        val hr=MetricHistoryRules.best(points,"HR",now.toEpochMilli())
        val o2=MetricHistoryRules.best(points,"O2",now.toEpochMilli())
        val latest=MetricHistoryRules.latest(points,"HR",now.toEpochMilli())
        val peak=MetricHistoryRules.peak(points,"HR",now.toEpochMilli())
        val coverage=hr?.let{PulseCoverageRules.assess(now,it.points.map{p->Instant.ofEpochMilli(p.time)})}
        return s.copy(avgBpm=hr?.mean?.roundToInt()?:s.avgBpm,sampleCount=hr?.points?.size?:s.sampleCount,
            pulseCoverage=coverage?:s.pulseCoverage,latestSampleIso=hr?.latest?.let{Instant.ofEpochMilli(it.time).toString()}?:s.latestSampleIso,
            avgSpo2=o2?.mean?:s.avgSpo2,spo2Count=o2?.points?.size?:s.spo2Count,oxygenLatestWall=o2?.latest?.time?:s.oxygenLatestWall,
            windowEnd=now,dataOrigins=s.dataOrigins+listOfNotNull(hr?.source,o2?.source,latest?.source),
            historySource=hr?.source,historyMinutes=hr?.minutes?:0,latestHeart=latest,peakHeart=peak?.roundToInt(),
            diagnostic=s.diagnostic+"\nLocal history: selected HR source=${hr?.source?:"none"}, observed minute buckets=${hr?.minutes?:0}, selected O2 source=${o2?.source?:"none"}. Minute-weighted sample means; no gap filling. Peak across valid sources. Sleep inference unchanged.")
    }
}
