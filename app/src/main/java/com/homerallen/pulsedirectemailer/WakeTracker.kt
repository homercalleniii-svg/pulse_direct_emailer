package com.homerallen.pulsedirectemailer
import android.content.Context
import android.os.SystemClock
import kotlin.math.abs
object WakeTracker {
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_sustained_wake",Context.MODE_PRIVATE)
    private fun read(c:Context):WakeEpisode {
        val p=prefs(c)
        return WakeEpisode(p.getLong("start",-1),p.getLong("last",-1),p.getInt("count",0),p.getLong("evidence",0))
    }
    @Synchronized fun reset(c:Context) { prefs(c).edit().clear().apply() }
    @Synchronized fun record(c:Context,s:PulseSummary) {
        val now=SystemClock.elapsedRealtime(); val wall=System.currentTimeMillis()
        val p=prefs(c); val old=read(c); val prevWall=p.getLong("wall",0)
        val discontinuity=old.last>=0 && (prevWall<=0 || abs((wall-prevWall)-(now-old.last))>120_000L)
        val next=WakeRules.observe(if(discontinuity) WakeEpisode() else old,now,s.likelihood.awakePercent,s.wakeEvidenceWall)
        p.edit().putLong("start",next.start).putLong("last",next.last).putInt("count",next.count)
            .putLong("evidence",next.evidenceWall).putLong("wall",if(next.last==old.last)prevWall else wall).apply()
    }
    @Synchronized fun label(c:Context,s:PulseSummary):String {
        val e=read(c); val now=SystemClock.elapsedRealtime()
        val wall=System.currentTimeMillis(); val prevWall=prefs(c).getLong("wall",0)
        val valid=e.last>=0 && now-e.last in 0L..WakeRules.MAX_GAP && prevWall>0 && abs((wall-prevWall)-(now-e.last))<=120_000L
        if(!valid || (s.likelihood.awakePercent ?: 0)<85 || s.wakeEvidenceWall<=0) return "Sustained wake not established"
        return if(e.sustained) "Sustained wake (est.): ${SleepEpisode.durationText(e.span)} observed"
            else "Wake evidence accumulating: ${e.count} observations, ${SleepEpisode.durationText(e.span)}"
    }
}
