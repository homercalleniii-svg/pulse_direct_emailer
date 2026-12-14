package com.homerallen.pulsedirectemailer

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

data class SleepSlice(val start:Long,val end:Long,val asleep:Boolean?)
data class NightSession(val start:Long,val end:Long,val stages:List<SleepSlice>,val source:String)
data class NightRecovery(val start:Long,val end:Long,val sleepMinutes:Int?,val efficiency:Int?,val coverage:Int,val quality:Int?,val source:String)
data class DailySignal(val latest:Double,val reference:Double?,val time:Long,val source:String,val baselineDays:Int)
data class RecoverySnapshot(val night:NightRecovery?=null,val steps:Long?=null,val hrv:DailySignal?=null,val resting:DailySignal?=null,val reserve:Int?=null,val energy:Int?=null,val evidence:String="Unavailable",val asOf:Long=0L,val lowEtaMinutes:Int?=null,val lowBeyondHorizon:Boolean=false)
object RecoveryRules {
    const val HOUR=3_600_000L
    const val LOW_ENERGY=25
    const val FORECAST_HOURS=12
    const val FORECAST_STEP_MIN=30
    const val HISTORY_MS=7*24*HOUR
    fun night(sessions:List<NightSession>,now:Long,zone:ZoneId):NightRecovery? {
        // Latest completed substantial sleep session, including shift-work and prior dates.
        val selected=sessions.filter{it.start>0 && it.end in (now-HISTORY_MS)..now && it.end-it.start in 3*HOUR..16*HOUR}
            .maxWithOrNull(compareBy<NightSession>{it.end}.thenBy{it.end-it.start})?:return null
        val stages=selected.stages.mapNotNull{val a=maxOf(it.start,selected.start);val b=minOf(it.end,selected.end);if(b>a)SleepSlice(a,b,it.asleep) else null}
        val bounds=stages.flatMap{listOf(it.start,it.end)}.distinct().sorted()
        var asleep=0L;var awake=0L
        for((a,b) in bounds.zipWithNext()) {
            val types=stages.filter{it.start<=a && it.end>=b}.map{it.asleep}.toSet()
            if(types==setOf(true))asleep+=b-a
            if(types==setOf(false))awake+=b-a
        }
        val known=asleep+awake
        val coverage=(100.0*known/(selected.end-selected.start)).roundToInt().coerceIn(0,100)
        if(known==0L || coverage<80)return NightRecovery(selected.start,selected.end,null,null,coverage,null,selected.source)
        val efficiency=100.0*asleep/known
        val durationScore=(asleep.toDouble()/(8*HOUR)).coerceIn(0.0,1.0)*100
        val score=(0.7*durationScore+0.3*efficiency).roundToInt().coerceIn(0,100)
        return NightRecovery(selected.start,selected.end,(asleep/60000).toInt(),efficiency.roundToInt(),coverage,score,selected.source)
    }
    fun chooseNight(live:NightRecovery?,cached:NightRecovery?,now:Long):NightRecovery? = listOfNotNull(live,cached)
        .filter{it.start>0 && it.end in (now-HISTORY_MS)..now && it.end-it.start in 3*HOUR..16*HOUR}
        .maxWithOrNull(compareBy<NightRecovery>{it.end}.thenBy{if(it.quality!=null)1 else 0}.thenBy{it.coverage})
    fun signal(points:List<MetricPoint>,now:Long,zone:ZoneId):DailySignal? {
        val valid=points.filter{it.value.isFinite()&&it.value>0&&it.time in (now-7*24*HOUR)..now&&it.source.isNotBlank()}
        val last=valid.maxByOrNull{it.time}?:return null
        if(now-last.time>24*HOUR)return null
        val date=Instant.ofEpochMilli(last.time).atZone(zone).toLocalDate()
        val days=valid.filter{it.source==last.source&&Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate()<date}
            .groupBy{Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate()}
            .values.map{median(it.map{p->p.value})}
        return DailySignal(last.value,if(days.size>=3)median(days) else null,last.time,last.source,days.size)
    }
    private fun median(values:List<Double>):Double {val a=values.sorted();return (a[(a.size-1)/2]+a[a.size/2])/2}
    fun calculate(night:NightRecovery?,steps:Long?,hrv:DailySignal?,resting:DailySignal?,now:Long,zone:ZoneId):RecoverySnapshot {
        val base=RecoverySnapshot(night,steps,hrv,resting,asOf=now)
        val quality=night?.quality?:return base
        val elapsed=now-night.end
        if(elapsed !in 0L..24*HOUR)return base
        val hours=elapsed.toDouble()/HOUR
        val stepDrain=steps?.takeIf{it>=0}?.let{(it/1000.0).coerceAtMost(15.0)}?:0.0
        val hrvDrain=hrv?.reference?.takeIf{it>0}?.let{((1-hrv.latest/it)*25).coerceIn(0.0,15.0)}?:0.0
        val restingDrain=resting?.reference?.let{((resting.latest-it)*0.8).coerceIn(0.0,12.0)}?:0.0
        val reserve=(quality-hours*3-stepDrain-hrvDrain-restingDrain).roundToInt().coerceIn(0,100)
        fun projectEnergy(at:Long):Int {
            val sinceSleep=at-night.end
            val remaining=(quality-sinceSleep.toDouble()/HOUR*3-stepDrain-hrvDrain-restingDrain).roundToInt().coerceIn(0,100)
            val localHour=Instant.ofEpochMilli(at).atZone(zone).hour
            val nightPenalty=if(localHour in 0..5)10 else 0
            val inertia=if(sinceSleep<30*60000L)10 else 0
            return (remaining-nightPenalty-inertia).coerceIn(0,100)
        }
        val energy=projectEnergy(now)
        // Conditional forecast: continued wakefulness, no added activity or physiological strain.
        // Sample every 30 minutes and never extrapolate beyond the model\u0027s 24h validity.
        val limit=minOf(FORECAST_HOURS*60,((24*HOUR-elapsed)/60000L).toInt())
        val eta=if(energy<=LOW_ENERGY)0 else (FORECAST_STEP_MIN..limit step FORECAST_STEP_MIN).firstOrNull{projectEnergy(now+it*60000L)<=LOW_ENERGY}
        val inputs=1+listOf(steps!=null,hrv?.reference!=null,resting?.reference!=null).count{it}
        return base.copy(reserve=reserve,energy=energy,evidence=if(inputs==4)"Full model inputs" else "Partial inputs ($inputs/4)",lowEtaMinutes=eta,lowBeyondHorizon=eta==null&&limit==FORECAST_HOURS*60)
    }
    fun lowEta(r:RecoverySnapshot?,awakePercent:Int?):String {
        if(r?.energy==null)return "N/A"
        if(r.energy<=LOW_ENERGY)return "Now"
        if(awakePercent==null||awakePercent<=50)return "N/A"
        return r.lowEtaMinutes?.let{"~"+duration(it)}?:if(r.lowBeyondHorizon)">12h" else "N/A"
    }
    fun duration(minutes:Int?):String=minutes?.let{"${it/60}h ${it%60}m"}?:"N/A"
}
