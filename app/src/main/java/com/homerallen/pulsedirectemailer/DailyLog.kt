package com.homerallen.pulsedirectemailer
import android.content.Context
import java.time.ZoneId
import org.json.JSONObject

object DailyLog {
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_daily_private",Context.MODE_PRIVATE)
    fun weight(c:Context,now:Long=System.currentTimeMillis(),zone:ZoneId=ZoneId.systemDefault()):DailyWeight? {
        val day=DailyRules.day(now,zone)
        return prefs(c).getString("weight_$day",null)?.let{DailyRules.weight(it)}?.let{DailyWeight(it,day)}
    }
    fun saveWeight(c:Context,value:Double,now:Long=System.currentTimeMillis()):Boolean {
        if(DailyRules.weight(value.toString())==null)return false
        return prefs(c).edit().putString("weight_"+DailyRules.day(now,ZoneId.systemDefault()),value.toString()).commit()
    }
    fun weights(c:Context):List<DailyWeight> = prefs(c).all.mapNotNull{(k,v)->
        if(!k.startsWith("weight_"))null else DailyRules.weight(v.toString())?.let{DailyWeight(it,k.removePrefix("weight_"))}
    }.sortedByDescending{it.day}
    fun checkIn(c:Context):EnergyCheckIn?=try {
        val j=JSONObject(prefs(c).getString("checkin",null)?:"{}")
        EnergyCheckIn(j.getLong("time"),j.getInt("energy"),j.getInt("restored"),j.getInt("sleepiness"),j.getInt("strain"),j.getInt("awakeHours")).takeIf{DailyRules.valid(it)}
    }catch(_:Exception){null}
    fun saveCheckIn(c:Context,v:EnergyCheckIn):Boolean {
        if(!DailyRules.valid(v))return false
        val j=JSONObject().put("time",v.time).put("energy",v.energy).put("restored",v.restored).put("sleepiness",v.sleepiness).put("strain",v.strain).put("awakeHours",v.awakeHours)
        return prefs(c).edit().putString("checkin",j.toString()).commit()
    }
    fun clear(c:Context)=prefs(c).edit().clear().commit()
}
