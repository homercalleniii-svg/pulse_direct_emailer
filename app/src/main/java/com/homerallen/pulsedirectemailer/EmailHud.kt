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
        val pulse=s.avgBpm?.let{"$it bpm"}
        val pulseFlag=s.pulseCoverage?.qualifier.orEmpty()
        val awake=s.likelihood.awakePercent
        val state=when{awake==null->"Unknown";s.likelihood.reason.startsWith("Active phone interaction observed")->"Awake • active phone use (high confidence)";awake>50->"Awake $awake% est.";else->"Asleep ${100-awake}% est."}
        val duration=sleepDurationMs?.let{SleepEpisode.durationText(it)}
        val sustained=wakeStatus.startsWith("Sustained wake (est.)")
        val status=when{duration!=null->"Sleep alert $duration est.";sustained->"Sustained wake est.";else->state}
        val r=s.recovery
        val subject="1 pulse"
        val latest=s.latestHeart?.let{"Latest: ${it.value.toInt()} bpm"}
        val peak=s.peakHeart?.let{"Peak: $it bpm"}
        val missing=BriefingRules.missing(s,now.toEpochMilli())
        val quality=if(missing.isEmpty())"HR/state fresh" else "Missing/stale: "+missing.joinToString(", ")
        val minutes=s.historyMinutes.coerceIn(0,60)
        val timing=scheduledSlot?.let{" • Slot ${stamp(Instant.ofEpochMilli(it),zone)}"}?:""
        val wake=if(sustained)" • "+wakeStatus.removePrefix("Sustained wake (est.): ")+" (est.)" else ""
        val night=r?.night
        val sleep=night?.let{n->
            val date=Instant.ofEpochMilli(n.end).atZone(zone).format(DateTimeFormatter.ofPattern("MMM d",Locale.US))
            val measured=n.sleepMinutes?.let{RecoveryRules.duration(it)+" asleep"}
            val interval=RecoveryRules.duration(((n.end-n.start)/60000L).toInt())+" session"
            val score=n.quality?.let{"Quality $it/100 est."}
            listOfNotNull("Latest sleep ($date): "+(measured?:interval),score,if(score==null)"Stage data incomplete" else null).joinToString(" • ")
        }?:"Sleep: awaiting synced record"
        val eta=if(r?.evidence?.startsWith("Low confidence")==true)null else RecoveryRules.lowEta(r,awake).takeUnless{it=="N/A"}
        val recovery=r?.energy?.let{"Energy: $it/100 est."+(eta?.let{" | ETA to low: $it (≤25; if awake, no added strain)"}?:"")+" • ${r.evidence}"}
        val heart=listOfNotNull(pulse?.let{"Heart rate: $it$pulseFlag • 60-min mean"},latest,peak,if(s.sampleCount>0)"${s.sampleCount} HR samples" else null).joinToString(" | ").ifEmpty{"Heart rate: awaiting readings"}
        val data="$quality"+(if(minutes>0)" • $minutes/60 min observed" else "")
        val body=listOf(
            "Homer • PULSE / BRIEFING • ${stamp(now,zone)} • $kind$timing",
            heart,
            sleep,
            "State: $state$wake"+(duration?.let{" • Sleep alert $it est."}?:""),
            if(recovery!=null)"$recovery • $data" else "Data: $data"
        ).joinToString("\n")
        return HudReport(subject,body)
    }
}
