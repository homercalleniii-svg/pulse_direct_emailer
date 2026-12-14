package com.homerallen.pulsedirectemailer

import java.util.Locale
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class PollStats(val elapsedMs:Long,val attempts:Int,val queryTimeouts:Int,val missing:List<String>)
data class HudReport(
    val subject:String,val body:String
)
object EmailHud {
    private const val RULE="━━━━━━━━━━━━━━━━━━━━"
    private const val THIN="────────────────────"
    private fun stamp(instant:Instant,zone:ZoneId)=instant.atZone(zone).format(DateTimeFormatter.ofPattern("MMM d, yyyy • HH:mm:ss z",Locale.US))
    private fun clock(instant:Instant,zone:ZoneId)=instant.atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm z",Locale.US))
    fun render(s:PulseSummary,version:String,kind:String,now:Instant,zone:ZoneId,wakeStatus:String,
        scheduledSlot:Long?=null,sleepDurationMs:Long?=null,lab:Boolean=false):HudReport {
        val coverage=s.pulseCoverage
        val pulse=s.avgBpm?.let{"$it BPM"} ?: "N/A"
        val oxygen=s.avgSpo2?.let{String.format(Locale.US,"%.1f%%",it)} ?: "N/A"
        val awake=s.likelihood.awakePercent
        val state=s.likelihood.label()
        val stateTitle=when { awake==null -> "UNDETERMINED"; awake>50 -> "LIKELY AWAKE"; else -> "LIKELY ASLEEP" }
        val score=awake?.let{if(it>50)it else 100-it}
        val pulseQuality=when {
            s.avgBpm==null -> "No synced readings"
            coverage==null -> "Coverage unknown"
            !coverage.fresh -> "Stale"
            !coverage.adequate -> "Sparse"
            else -> "Fresh • distributed samples"
        }
        val sustained=wakeStatus.startsWith("Sustained wake (est.)")
        val duration=sleepDurationMs?.let{SleepEpisode.durationText(it)}
        val subject="PULSE | $pulse${coverage?.qualifier.orEmpty()} | SpO₂ $oxygen | $state" +
            (if(sustained) " | Sustained wake" else "") + (duration?.let{" | Sleep alert $it"}?:"")
        val window=if(s.windowEnd!=null) "${clock(s.windowEnd.minusSeconds(3600),zone)} – ${clock(s.windowEnd,zone)}" else "Unavailable"
        val body=buildString {
            appendLine("P U L S E   /   T E L E M E T R Y")
            appendLine("HEALTH STATUS  •  v$version")
            appendLine(RULE)
            appendLine(stamp(now,zone))
            appendLine("Report: ${kind.uppercase(Locale.US)}")
            scheduledSlot?.let{appendLine("Scheduled: ${stamp(Instant.ofEpochMilli(it),zone)}")}
            appendLine("Data window: $window")
            appendLine()
            appendLine("01 / VITALS")
            appendLine(THIN)
            appendLine("♥  HEART RATE")
            appendLine("$pulse  •  60-min sample mean")
            s.historySource?.let{appendLine("History: "+if(it=="com.garmin.android.apps.connectmobile")"Garmin Connect" else it);appendLine("Observed minutes: ${s.historyMinutes}/60");appendLine("Mean: equal weight per sampled minute")}
            s.latestHeart?.let{appendLine("Latest HR: ${it.value.toInt()} BPM • ${((now.toEpochMilli()-it.time).coerceAtLeast(0))/1000}s ago")}
            s.peakHeart?.let{appendLine("Hourly peak: $it BPM")}
            appendLine("Quality: $pulseQuality")
            if(s.avgBpm!=null) {
                appendLine("Samples: ${s.sampleCount}")
                coverage?.let{
                    appendLine("Latest: ${it.ageMinutes?.let{age->"${age}m ago"}?:"Unknown"} • Span: ${it.spanMinutes}m")
                }
            }
            appendLine()
            appendLine("◉  BLOOD OXYGEN")
            appendLine("$oxygen  •  60-min sample mean")
            appendLine(if(s.avgSpo2!=null) "Samples: ${s.spo2Count}" else "No synced readings")
            appendLine()
            appendLine("02 / CONSCIOUS STATE")
            appendLine(THIN)
            appendLine(stateTitle)
            if(score!=null) {
                val filled=(score/10).coerceIn(0,10)
                appendLine("["+"■".repeat(filled)+"□".repeat(10-filled)+"]  $score% est.")
            } else appendLine("Insufficient or conflicting evidence")
            appendLine("Basis: ${s.likelihood.reason}")
            appendLine("Sustained wake: "+when {
                sustained -> wakeStatus.removePrefix("Sustained wake (est.): ")
                wakeStatus.startsWith("Wake evidence accumulating: ") -> wakeStatus.removePrefix("Wake evidence accumulating: ")+" (pending)"
                else -> "Not established"
            })
            duration?.let{appendLine("Sleep alert: $it observed (est.)")}
            appendLine()
            appendLine("03 / ACQUISITION")
            appendLine(THIN)
            appendLine("Source: Health Connect / local history")
            if(s.dataOrigins.isNotEmpty()) appendLine("Provider: "+s.dataOrigins.map{if(it=="com.garmin.android.apps.connectmobile")"Garmin Connect" else it}.distinct().sorted().joinToString(", "))
            s.pollStats?.let{
                appendLine(String.format(Locale.US,"Polling: %.1fs • %d queries",it.elapsedMs/1000.0,it.attempts))
                if(it.missing.isNotEmpty()) appendLine("Pending: ${it.missing.joinToString(", ").replace("SpO2","SpO₂")}")
                else appendLine("Requested metrics available")
            }
            appendLine(RULE)
            appendLine("State score is an estimate, not a clinical probability.")
            appendLine("Sustained state is based on observations, not continuous monitoring.")
            if(lab) {
                appendLine()
                appendLine("LAB / ENGINEERING APPENDIX")
                appendLine(RULE)
                appendLine(s.diagnostic)
            }
        }.trimEnd()
        return HudReport(subject,body)
    }
}
