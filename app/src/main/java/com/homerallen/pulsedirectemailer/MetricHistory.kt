package com.homerallen.pulsedirectemailer
import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import kotlin.math.roundToInt

object MetricHistory {
    private class Db(c:Context):SQLiteOpenHelper(c,"pulse_metrics.db",null,1) {
        override fun onCreate(db:SQLiteDatabase) {
            db.execSQL("CREATE TABLE metrics(metric TEXT NOT NULL, ts INTEGER NOT NULL, value REAL NOT NULL, source TEXT NOT NULL, PRIMARY KEY(metric,ts,source))")
            db.execSQL("CREATE INDEX metric_time ON metrics(ts)")
        }
        override fun onUpgrade(db:SQLiteDatabase,old:Int,new:Int) {}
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
                d.setTransactionSuccessful()
            } finally {d.endTransaction()}
        } catch(_:Exception) {android.util.Log.w("PulseHistory","Metric history write failed")}
    }
    @Synchronized fun hour(c:Context,now:Long):List<MetricPoint> = try {
        val out=mutableListOf<MetricPoint>()
        db(c).readableDatabase.query("metrics",arrayOf("metric","ts","value","source"),"ts BETWEEN ? AND ?",arrayOf((now-MetricHistoryRules.HOUR).toString(),now.toString()),null,null,"ts").use{cur->
            while(cur.moveToNext())out.add(MetricPoint(cur.getString(0),cur.getLong(1),cur.getDouble(2),cur.getString(3)))
        };out
    } catch(_:Exception){emptyList()}
    @Synchronized fun clear(c:Context){db(c).writableDatabase.delete("metrics",null,null)}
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
            avgSpo2=o2?.mean?:s.avgSpo2,spo2Count=o2?.points?.size?:s.spo2Count,
            windowEnd=now,dataOrigins=s.dataOrigins+listOfNotNull(hr?.source,o2?.source,latest?.source),
            historySource=hr?.source,historyMinutes=hr?.minutes?:0,latestHeart=latest,peakHeart=peak?.roundToInt(),
            diagnostic=s.diagnostic+"\nLocal history: selected HR source=${hr?.source?:"none"}, observed minute buckets=${hr?.minutes?:0}, selected O2 source=${o2?.source?:"none"}. Minute-weighted sample means; no gap filling. Peak across valid sources. Sleep inference unchanged.")
    }
}
