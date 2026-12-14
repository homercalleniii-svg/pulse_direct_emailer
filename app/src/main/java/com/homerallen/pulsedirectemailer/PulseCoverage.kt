package com.homerallen.pulsedirectemailer
import java.time.Instant
import java.time.Duration
data class PulseCoverage(val count:Int,val ageMinutes:Long?,val spanMinutes:Long,val maxGapMinutes:Long,val fresh:Boolean,val covered:Boolean) {
    val adequate:Boolean get()=fresh && covered && count>=10
    val qualifier:String get()=when { count==0 -> ""; !fresh -> " (stale)"; !adequate -> " (sparse)"; else -> "" }
}
object PulseCoverageRules {
    fun assess(now:Instant,times:Collection<Instant>):PulseCoverage {
        val samples=times.filter { !it.isAfter(now) && !it.isBefore(now.minusSeconds(3600)) }.distinct().sorted()
        if(samples.isEmpty()) return PulseCoverage(0,null,0,0,false,false)
        val age=Duration.between(samples.last(),now)
        val span=Duration.between(samples.first(),samples.last())
        val gap=samples.zipWithNext().maxOfOrNull { (a,b)->Duration.between(a,b) } ?: Duration.ZERO
        return PulseCoverage(samples.size,age.toMinutes(),span.toMinutes(),gap.toMinutes(),age<Duration.ofMinutes(10),span>=Duration.ofMinutes(40)&&gap<=Duration.ofMinutes(15))
    }
}
