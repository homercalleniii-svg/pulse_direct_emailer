package com.homerallen.pulsedirectemailer

data class PhoneObservation(val startWall:Long,val endWall:Long,val interactionWall:Long=0L,val unlockedAtEnd:Boolean=false,val completed:Boolean=false) {
    val activeInteraction:Boolean get()=completed && startWall>0 && endWall>=startWall && interactionWall in startWall..endWall
    val strongWake:Boolean get()=activeInteraction && unlockedAtEnd
}
object PhoneObservationRules {
    const val WINDOW_MS=15_000L
    const val SAMPLE_MS=1_000L
    fun apply(previous:Likelihood,observation:PhoneObservation):Likelihood =
        if(observation.strongWake)Likelihood(99,"Active phone interaction observed (15s window)") else previous
}
