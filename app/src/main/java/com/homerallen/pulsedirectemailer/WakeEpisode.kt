package com.homerallen.pulsedirectemailer
data class WakeEpisode(val start:Long=-1,val last:Long=-1,val count:Int=0,val evidenceWall:Long=0) {
    val span:Long get()=if(start>=0 && last>=start) last-start else 0
    val sustained:Boolean get()=count>=3 && span>=30*60_000L
}
object WakeRules {
    const val MAX_GAP=25*60_000L
    // A fresh high-confidence observation is required; no extrapolation from missing data.
    fun observe(old:WakeEpisode,now:Long,score:Int?,evidenceWall:Long):WakeEpisode {
        if(now<0 || score==null || score<85 || evidenceWall<=0) return WakeEpisode()
        if(old.start<0 || old.last<old.start || now<old.last || now-old.last>MAX_GAP) return WakeEpisode(now,now,1,evidenceWall)
        if(evidenceWall<=old.evidenceWall || now==old.last) return old
        return old.copy(last=now,count=old.count+1,evidenceWall=evidenceWall)
    }
}
