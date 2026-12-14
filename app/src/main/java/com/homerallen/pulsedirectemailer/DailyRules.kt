package com.homerallen.pulsedirectemailer
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

data class DailyWeight(val pounds:Double,val day:String)
data class EnergyCheckIn(val time:Long,val energy:Int,val restored:Int,val sleepiness:Int,val strain:Int,val awakeHours:Int)
object DailyRules {
    const val MAX_CHECKIN_MS=4*3600000L
    fun day(now:Long,zone:ZoneId)=Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
    fun weight(text:String):Double?=text.trim().toDoubleOrNull()?.takeIf{it.isFinite()&&it in 40.0..1000.0}
    fun valid(c:EnergyCheckIn)=c.time>0&&listOf(c.energy,c.restored,c.sleepiness,c.strain).all{it in 0..10}&&c.awakeHours in 0..24
    fun fresh(c:EnergyCheckIn?,now:Long)=c!=null&&valid(c)&&now-c.time in 0L until MAX_CHECKIN_MS
    fun today(w:DailyWeight?,now:Long,zone:ZoneId)=w?.takeIf{it.day==day(now,zone)&&it.pounds.isFinite()&&it.pounds in 40.0..1000.0}
    // Subjective energy is the strongest input. Other responses add context, not diagnosis.
    fun subjective(c:EnergyCheckIn):Int? {
        if(!valid(c))return null
        return (c.energy*6.0+c.restored*1.5+(10-c.sleepiness)*1.5+(10-c.strain)*0.5+(24-c.awakeHours)/24.0*5).roundToInt().coerceIn(0,100)
    }
    fun blend(r:RecoverySnapshot?,c:EnergyCheckIn?,now:Long):RecoverySnapshot? {
        if(!fresh(c,now))return r
        val usable=r?.takeIf{it.energy!=null&&it.asOf>0&&now-it.asOf in 0L until BriefingRules.FRESH_MS}
        val check=c!!
        val reported=subjective(check)?:return r
        val hours=(now-check.time)/3600000.0
        val adjusted=(reported-hours*(3.0+check.strain/10.0)).coerceIn(0.0,100.0)
        val base=usable?:RecoverySnapshot(asOf=now)
        val sensor=base.energy
        val weight=0.5*(1-(now-check.time).toDouble()/MAX_CHECKIN_MS)
        val value=if(sensor==null)adjusted.roundToInt() else (sensor*(1-weight)+adjusted*weight).roundToInt()
        // A check-in changes the underlying assumptions, so don't retain a stale forecast.
        val evidence=if(sensor==null)"Low confidence: self-reported energy only" else base.evidence+"; recent self-report blended"
        return base.copy(energy=value,evidence=evidence,asOf=now,lowEtaMinutes=null,lowBeyondHorizon=false)
    }
}
