package com.homerallen.pulsedirectemailer
import java.time.Instant
import java.time.ZoneId

data class PollStats(val elapsedMs:Long,val attempts:Int,val queryTimeouts:Int,val missing:List<String>)
data class HudReport(val subject:String,val body:String){val hasContent:Boolean get()=body.isNotBlank()}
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
        scheduledSlot:Long?=null,sleepDurationMs:Long?=null,lab:Boolean=false,dailyWeight:DailyWeight?=null,currentStatus:String?=null,manualFields:ManualFields=ManualFields(status=currentStatus?.let{TimestampedText(it)})):HudReport {
        val wall=now.toEpochMilli()
        val pulseTime=s.latestHeart?.time?:runCatching{Instant.parse(s.latestSampleIso).toEpochMilli()}.getOrNull()
        val pulse=s.avgBpm?.takeIf{it in 1..300&&s.pulseCoverage?.fresh!=false&&BriefingRules.fresh(pulseTime,wall)}?.let{"$it bpm"+s.pulseCoverage?.qualifier.orEmpty()}
        val awake=s.likelihood.awakePercent?.takeIf{it in 0..100&&it!=50&&BriefingRules.fresh(s.stateObservedWall,wall)}
        val state=awake?.let{"${it>50} (${if(it>50)it else 100-it}% est.)"}
        val r=s.recovery
        val energy=r?.energy?.takeIf{it in 0..100&&BriefingRules.fresh(r.asOf,wall)}
        val weight=DailyRules.today(dailyWeight,wall,zone)
        val status=TimestampedTextRules.line("Status",manualFields.status,wall,zone)
        val notes=TimestampedTextRules.line("Notes",manualFields.notes,wall,zone)
        return HudReport("1 pulse",listOfNotNull(
            pulse?.let{"Pulse: $it"},
            state?.let{"Awake: $it"},
            energy?.let{"Energy Level (est. ${energyConfidence(r)} confidence): $it/100"},
            weight?.let{"Weight: "+String.format(java.util.Locale.US,"%.1f",it.pounds)+" lbs"},
            status,
            notes
        ).plus(JournalRules.reportLines(manualFields.journal,wall,zone)).joinToString("\n"))
    }
}
