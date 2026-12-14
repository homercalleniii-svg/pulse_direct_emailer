package com.homerallen.pulsedirectemailer
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

// Original, unvalidated model. Historical mode estimates a typical day, not actual sleep.
object EnergyModel {
    private const val H=RecoveryRules.HOUR
    private fun validNight(n:NightRecovery,now:Long)=n.start>0&&n.end in (now-RecoveryRules.HISTORY_MS)..now&&n.end-n.start in 3*H..16*H
    private fun median(a:List<Double>):Double {val s=a.sorted();return (s[(s.size-1)/2]+s[s.size/2])/2}
    fun history(nights:List<NightRecovery>,now:Long,zone:ZoneId):List<NightRecovery> =
        nights.filter{validNight(it,now)}.groupBy{Instant.ofEpochMilli(it.end).atZone(zone).toLocalDate()}
            .values.map{day->day.maxWithOrNull(compareBy<NightRecovery>{if(it.quality!=null)1 else 0}.thenBy{it.end})!!}
    fun anchor(night:NightRecovery?,now:Long,zone:ZoneId):Long? {
        if(night==null||!validNight(night,now))return null
        if(now-night.end<=24*H)return night.end
        val local=Instant.ofEpochMilli(now).atZone(zone)
        val usual=Instant.ofEpochMilli(night.end).atZone(zone).toLocalTime()
        val candidate=local.toLocalDate().atTime(usual).atZone(zone).toInstant().toEpochMilli()
        return if(candidate<=now)candidate else local.toLocalDate().minusDays(1).atTime(usual).atZone(zone).toInstant().toEpochMilli()
    }
    fun currentPulse(points:List<MetricPoint>,now:Long):MetricSeries? =
        MetricHistoryRules.best(points,"HR",now)?.takeIf{it.minutes>=3&&now-it.latest.time in 0L..10*60000L}
    fun pulseDrain(points:List<MetricPoint>,now:Long):Double? {
        val current=currentPulse(points,now)?:return null
        val prior=points.filter{MetricHistoryRules.valid(it)&&it.metric=="HR"&&it.source==current.source&&it.time in (now-7*24*H) until (now-H)}
            .groupBy{it.time/60000}.values.map{v->v.map{it.value}.average()}
        if(prior.size<30)return null
        // Elevated pulse is nonspecific; cap this contextual strain term.
        return ((current.mean-median(prior))*0.25).coerceIn(0.0,8.0)
    }
    fun estimate(night:NightRecovery?,nights:List<NightRecovery>,steps:Long?,hrv:DailySignal?,resting:DailySignal?,points:List<MetricPoint>,now:Long,zone:ZoneId):RecoverySnapshot {
        val base=RecoverySnapshot(night,steps,hrv,resting,asOf=now)
        val a=anchor(night,now,zone)?:return base
        val age=now-night!!.end
        val historical=age>24*H
        val intervalOnly=night.quality==null
        val history=history(nights+night,now,zone)
        val known=history.mapNotNull{it.quality?.takeIf{q->q in 0..100}?.toDouble()}
        val intervalScore={n:NightRecovery-> ((n.end-n.start).toDouble()/(8*H)*75).coerceIn(0.0,75.0)}
        val quality=if(historical) {
            if(known.isNotEmpty())median(known) else median(history.map(intervalScore))
        } else night.quality?.toDouble()?:intervalScore(night)
        val pulse=currentPulse(points,now)
        val hrDrain=pulseDrain(points,now)
        val hrvFresh=hrv?.takeIf{now-it.time in 0L..24*H && it.latest.isFinite()&&it.latest>0}
        val restFresh=resting?.takeIf{now-it.time in 0L..24*H && it.latest.isFinite()&&it.latest>0}
        val hrvDrain=hrvFresh?.reference?.takeIf{it.isFinite()&&it>0}?.let{((1-hrvFresh.latest/it)*25).coerceIn(0.0,15.0)}
        val rhrDrain=restFresh?.reference?.takeIf{it.isFinite()&&it>0}?.let{((restFresh.latest-it)*0.8).coerceIn(0.0,12.0)}
        val stepDrain=steps?.takeIf{it>=0}?.let{(it/1000.0).coerceAtMost(15.0)}
        // Historical projections require some current corroboration; never replay yesterday as today's measurement.
        if(historical&&pulse==null&&hrvFresh==null&&restFresh==null&&(steps?:0)<=0)return base
        val drain=(stepDrain?:0.0)+(hrvDrain?:0.0)+maxOf(rhrDrain?:0.0,hrDrain?:0.0)
        fun reserve(at:Long)=(quality-(at-a).toDouble()/H*3-drain).roundToInt().coerceIn(0,100)
        fun energy(at:Long):Int {
            val hour=Instant.ofEpochMilli(at).atZone(zone).hour
            return (reserve(at)-(if(hour in 0..5)10 else 0)-(if(at-a<30*60000L)10 else 0)).coerceIn(0,100)
        }
        val value=energy(now)
        val limit=minOf(720,((24*H-(now-a))/60000).toInt()).coerceAtLeast(0)
        // ETA only for current-day measured sleep; historical assumed wake time cannot anchor a credible countdown.
        val eta=if(historical||intervalOnly)null else if(value<=25)0 else (30..limit step 30).firstOrNull{energy(now+it*60000L)<=25}
        val inputs=1+listOf(stepDrain,hrvDrain,rhrDrain,hrDrain).count{it!=null}
        val evidence=when {
            historical->"Low confidence: historical sleep pattern (${history.size} day(s)), assumed wake time; $inputs/5 inputs"
            intervalOnly->"Low confidence: sleep-session duration proxy; $inputs/5 inputs"
            else->"Estimated from dated sleep; $inputs/5 inputs"
        }
        return base.copy(reserve=reserve(now),energy=value,evidence=evidence,lowEtaMinutes=eta,lowBeyondHorizon=!historical&&!intervalOnly&&eta==null&&limit==720)
    }
}
