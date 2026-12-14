package com.homerallen.pulsedirectemailer
import java.time.Instant
import java.time.ZoneId

data class PollStats(val elapsedMs:Long,val attempts:Int,val queryTimeouts:Int,val missing:List<String>)
data class HudReport(val subject:String,val body:String)
object EmailHud {
    // Qualitative input-evidence confidence, not a calibrated accuracy probability.
    fun energyConfidence(r:RecoverySnapshot?):String {
        if(r?.energy==null)return "unknown"
        if(r.evidence.startsWith("Low confidence",ignoreCase=true))return "low"
        val inputs=Regex("(\\d+)/5 inputs").find(r.evidence)?.groupValues?.get(1)?.toIntOrNull()
        return if(r.night?.quality!=null && inputs!=null && inputs>=3)"moderate" else "low"
    }
    @Suppress("UNUSED_PARAMETER")
    fun render(s:PulseSummary,version:String,kind:String,now:Instant,zone:ZoneId,wakeStatus:String,
        scheduledSlot:Long?=null,sleepDurationMs:Long?=null,lab:Boolean=false,dailyWeight:DailyWeight?=null):HudReport {
        val pulse=s.avgBpm?.takeIf{it in 1..300}?.let{"$it bpm"+s.pulseCoverage?.qualifier.orEmpty()}?:"awaiting reading"
        val awake=s.likelihood.awakePercent?.takeIf{it in 0..100&&it!=50}
        val state=awake?.let{"${it>50} (${if(it>50)it else 100-it}% est.)"}?:"unknown"
        val r=s.recovery
        val energy=r?.energy?.takeIf{it in 0..100}
        return HudReport("1 pulse",listOf(
            "Pulse: $pulse",
            "Awake: $state",
            if(energy!=null)"Energy Level (est. ${energyConfidence(r)} confidence): $energy/100" else "Energy Level: awaiting data"
        ).plus(listOfNotNull(DailyRules.today(dailyWeight,now.toEpochMilli(),zone)?.let{ "Weight: "+String.format(java.util.Locale.US,"%.1f",it.pounds)+" lbs" })).joinToString("\n"))
    }
}
