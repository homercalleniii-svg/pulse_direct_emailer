package com.homerallen.pulsedirectemailer
import android.content.Context
import java.time.ZoneId
object LocalProductMetrics {
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_local_product_metrics",Context.MODE_PRIVATE)
    fun enabled(c:Context)=prefs(c).getBoolean("enabled",false)
    @Synchronized fun setEnabled(c:Context,enabled:Boolean){val p=prefs(c);if(!enabled)p.edit().clear().apply() else p.edit().putBoolean("enabled",true).apply()}
    @Synchronized fun value(c:Context){
        if(!enabled(c))return
        val p=prefs(c);val day=DailyRules.day(System.currentTimeMillis(),ZoneId.systemDefault())
        val first=p.getString("first",null)?:day
        val dates=(p.getStringSet("days",emptySet()).orEmpty()+day).sorted().takeLast(366).toSet()
        p.edit().putString("first",first).putStringSet("days",dates).apply()
    }
    @Synchronized fun share(c:Context){
        if(!enabled(c))return
        val p=prefs(c);val count=p.getInt("share_chooser",0);p.edit().putInt("share_chooser",if(count==Int.MAX_VALUE)count else count+1).apply()
    }
    fun summary(c:Context):String {
        if(!enabled(c))return "Off. No product metrics collected."
        val p=prefs(c);val days=p.getStringSet("days",emptySet()).orEmpty();val first=p.getString("first",null)
        return "Qualified dashboard days: ${days.size}\nFirst qualified day: ${first?:"Not started"}\nShare chooser launches: ${p.getInt("share_chooser",0)}\nLocal only; not cohort or referral statistics."
    }
}
