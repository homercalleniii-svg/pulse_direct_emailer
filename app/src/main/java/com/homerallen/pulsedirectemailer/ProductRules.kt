package com.homerallen.pulsedirectemailer
import java.time.LocalDate
import java.time.ZoneId
data class TodayView(val pulse:String?,val energy:String?,val awake:String?,val weight:String?) {
    val hasValue get()=listOf(pulse,energy,awake,weight).any{!it.isNullOrBlank()}
}
object ProductRules {
    fun today(report:HudReport):TodayView {
        val items=SnapshotRules.available(report).associate{it.field to it.value}
        return TodayView(items[SnapshotField.PULSE]?.removePrefix("Pulse: "),items[SnapshotField.ENERGY]?.substringAfter(": "),items[SnapshotField.AWAKE]?.removePrefix("Awake: "),items[SnapshotField.WEIGHT]?.removePrefix("Weight: "))
    }
    fun weightTrend(weights:List<DailyWeight>,today:String):List<DailyWeight> {
        val end=runCatching{LocalDate.parse(today)}.getOrNull()?:return emptyList()
        return weights.filter{w->val d=runCatching{LocalDate.parse(w.day)}.getOrNull();d!=null&&!d.isAfter(end)&&!d.isBefore(end.minusDays(29))&&DailyRules.weight(w.pounds.toString())!=null}.distinctBy{it.day}.sortedBy{it.day}
    }
    fun dailyPulse(points:List<MetricPoint>,now:Long,zone:ZoneId):List<Pair<String,Double>> =
        points.filter{MetricHistoryRules.valid(it)&&it.metric=="HR"&&it.time in (now-MetricHistoryRules.RETENTION)..now}
            .groupBy{DailyRules.day(it.time,zone)}.toSortedMap().map{(day,rows)->
                val selected=rows.groupBy{it.source}.maxWithOrNull(compareBy<Map.Entry<String,List<MetricPoint>>>{it.value.map{p->p.time/60000}.distinct().size}.thenBy{it.key})!!.value
                day to selected.groupBy{it.time/60000}.values.map{v->v.map{it.value}.average()}.average()
            }
    fun allowedBroadcast(action:String?)=action in setOf("com.homerallen.pulsedirectemailer.SEND_SLOT","android.intent.action.BOOT_COMPLETED","android.intent.action.MY_PACKAGE_REPLACED","android.intent.action.TIME_SET","android.intent.action.TIMEZONE_CHANGED","android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")
    fun retentionDay(first:String,active:Collection<String>,day:Int):Boolean? {
        if(day<0)return null
        val date=runCatching{LocalDate.parse(first).plusDays(day.toLong()).toString()}.getOrNull()?:return null
        return date in active
    }
}
