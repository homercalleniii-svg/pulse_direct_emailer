package com.homerallen.pulsedirectemailer
import java.time.Instant
import kotlin.math.roundToInt

data class MetricPoint(val metric:String,val time:Long,val value:Double,val source:String)
data class MetricSeries(val source:String,val points:List<MetricPoint>,val mean:Double,val latest:MetricPoint,val peak:Double,val minutes:Int)
object MetricHistoryRules {
    const val HOUR=3600000L
    const val RETENTION=7*24*HOUR
    fun valid(p:MetricPoint)=p.time>0 && p.source.isNotBlank() && p.value.isFinite() && when(p.metric){
        "HR" -> p.value in 1.0..300.0
        "O2" -> p.value>0.0 && p.value<=100.0
        "STATE" -> p.value in 0.0..100.0
        "HRV" -> p.value>0.0 && p.value<=1000.0
        "RHR" -> p.value in 1.0..300.0
        else -> false
    }
    fun inHour(points:List<MetricPoint>,metric:String,now:Long)=points.filter{valid(it)&&it.metric==metric&&it.time in (now-HOUR)..now}
    fun best(points:List<MetricPoint>,metric:String,now:Long):MetricSeries? {
        return inHour(points,metric,now).groupBy{it.source}.map { (source,raw)->
            val unique=raw.groupBy{it.time}.values.map{same->same.first().copy(value=same.map{it.value}.average())}.sortedBy{it.time}
            val buckets=unique.groupBy{it.time/60000L}
            // Equal weight per observed minute, not per packet; missing minutes are not filled.
            MetricSeries(source,unique,buckets.values.map{v->v.map{it.value}.average()}.average(),unique.last(),unique.maxOf{it.value},buckets.size)
        }.maxWithOrNull(compareBy<MetricSeries>{it.minutes}.thenBy{it.points.last().time-it.points.first().time}.thenBy{it.latest.time}.thenBy{it.points.size}.thenBy{it.source})
    }
    fun latest(points:List<MetricPoint>,metric:String,now:Long)=inHour(points,metric,now).maxByOrNull{it.time}
    fun peak(points:List<MetricPoint>,metric:String,now:Long)=inHour(points,metric,now).maxOfOrNull{it.value}
    fun parseHeartRate(bytes:ByteArray):Int? {
        if(bytes.size<2)return null
        val flags=bytes[0].toInt() and 255
        if(flags and 4 !=0 && flags and 2 ==0)return null // sensor contact supported but absent
        val bpm=if(flags and 1==0)bytes[1].toInt() and 255 else {
            if(bytes.size<3)return null
            (bytes[1].toInt() and 255) or ((bytes[2].toInt() and 255) shl 8)
        }
        return bpm.takeIf{it in 1..300}
    }
}
