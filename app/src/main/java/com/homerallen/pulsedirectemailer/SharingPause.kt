package com.homerallen.pulsedirectemailer
import android.content.Context
object SharingPause {
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_daily_private",Context.MODE_PRIVATE)
    fun paused(c:Context)=prefs(c).getBoolean("master_sharing_paused",true)
    fun generation(c:Context)=prefs(c).getLong("sharing_generation",0)
    fun allowed(c:Context,generation:Long)=!paused(c)&&generation(c)==generation
    @Synchronized fun set(c:Context,paused:Boolean):Boolean {
        val p=prefs(c)
        if(!p.edit().putBoolean("master_sharing_paused",paused).putLong("sharing_generation",generation(c)+1).commit())return false
        PulseSchedule.refreshAfterPrivacyChange(c)
        ManualGarminBriefing.cancel(c)
        SleepAlerts.reset(c)
        return true
    }
}
