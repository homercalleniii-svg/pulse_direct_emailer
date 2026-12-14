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
    fun saveWeightForDay(c:Context,day:String,value:Double):Boolean {
        if(!DataManagementRules.validWeightDay(day,DailyRules.day(System.currentTimeMillis(),ZoneId.systemDefault()))||DailyRules.weight(value.toString())==null)return false
        return prefs(c).edit().putString("weight_$day",value.toString()).commit()
    }
    fun deleteWeightForDay(c:Context,day:String):Boolean {
        if(!DataManagementRules.validWeightDay(day,DailyRules.day(System.currentTimeMillis(),ZoneId.systemDefault())))return false
        return prefs(c).edit().remove("weight_$day").commit()
    }
    fun deleteCheckIn(c:Context):Boolean=prefs(c).edit().remove("checkin").commit()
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
    fun manualFields(c:Context):ManualFields {
        val stored=prefs(c).all
        fun read(key:String,normalize:(String)->String?):TimestampedText? {
            val text=(stored[key] as? String)?.let(normalize)?.takeIf{it.isNotEmpty()}?:return null
            return TimestampedText(text,(stored[key+"_time"] as? Long)?.takeIf{it>0})
        }
        return ManualFields(status=read("manual_status",ManualStatusRules::normalize),journal=JournalStore.read(stored).orEmpty())
    }
    fun status(c:Context):String?=manualFields(c).status?.text
    private fun applyText(c:Context,key:String,normalized:String?,now:Long):Boolean {
        if(normalized==null||now<=0)return false
        val edit=prefs(c).edit()
        if(normalized.isEmpty())edit.remove(key).remove(key+"_time")
        else edit.putString(key,normalized).putLong(key+"_time",now)
        return edit.commit()
    }
    fun applyStatus(c:Context,raw:String,now:Long=System.currentTimeMillis()):Boolean =
        applyText(c,"manual_status",ManualStatusRules.normalize(raw),now)
    fun clearWeight(c:Context,now:Long=System.currentTimeMillis()):Boolean=prefs(c).edit().remove("weight_"+DailyRules.day(now,ZoneId.systemDefault())).commit()
    fun clear(c:Context)=JournalStore.clearPrivateData(c)
}
