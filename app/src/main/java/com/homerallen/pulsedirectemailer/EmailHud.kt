package com.homerallen.pulsedirectemailer
import java.util.Locale
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class PollStats(val elapsedMs:Long,val attempts:Int,val queryTimeouts:Int,val missing:List<String>)
data class HudReport(val subject:String,val body:String)
object EmailHud {
    private fun stamp(i:Instant,z:ZoneId)=i.atZone(z).format(DateTimeFormatter.ofPattern("MMM d, HH:mm z",Locale.US))
    fun render(s:PulseSummary,version:String,kind:String,now:Instant,zone:ZoneId,wakeStatus:String,
        scheduledSlot:Long?=null,sleepDurationMs:Long?=null,lab:Boolean=false):HudReport {
        val pulse=s.avgBpm?.let{"$it bpm"}?:"N/A"
        val pulseFlag=s.pulseCoverage?.qualifier.orEmpty()
        val oxygen=s.avgSpo2?.let{String.format(Locale.US,"%.1f%%",it)}?:"N/A"
        val oxygenFlag=if(s.avgSpo2!=null&&!BriefingRules.fresh(s.oxygenLatestWall,now.toEpochMilli()))" (stale/age unknown)" else ""
        val awake=s.likelihood.awakePercent
        val state=when{awake==null->"Unknown";awake>50->"Awake $awake% est.";else->"Asleep ${100-awake}% est."}
        val duration=sleepDurationMs?.let{SleepEpisode.durationText(it)}
        val sustained=wakeStatus.startsWith("Sustained wake (est.)")
        val status=when{duration!=null->"Sleep alert $duration est.";sustained->"Sustained wake est.";else->state}
        val subject="PULSE • HR $pulse$pulseFlag | SpO₂ $oxygen$oxygenFlag | $status"
        val latest=s.latestHeart?.let{"${it.value.toInt()} bpm"}?:"N/A"
        val peak=s.peakHeart?.let{"$it bpm"}?:"N/A"
        val missing=BriefingRules.missing(s,now.toEpochMilli())
        val quality=if(missing.isEmpty())"Metrics fresh" else "Missing/stale: "+missing.joinToString(", ").replace("SpO2","SpO₂")
        val timing=scheduledSlot?.let{" • Slot ${stamp(Instant.ofEpochMilli(it),zone)}"}?:""
        val wake=if(sustained)" • "+wakeStatus.removePrefix("Sustained wake (est.): ")+" (est.)" else ""
        val body=listOf(
            "PULSE / BRIEFING • ${stamp(now,zone)} • $kind$timing",
            "Heart rate: $pulse$pulseFlag avg | Latest $latest | Peak $peak",
            "Blood oxygen: $oxygen$oxygenFlag avg • ${s.spo2Count} samples",
            "State: $state$wake"+(duration?.let{" • Sleep alert $it est."}?:""),
            "60-min sample means • $quality"
        ).joinToString("\n")
        return HudReport(subject,body)
    }
}
