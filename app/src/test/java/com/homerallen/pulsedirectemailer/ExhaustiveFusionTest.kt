package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class ExhaustiveFusionTest {
    private fun cases(): Sequence<StateEvidence> = sequence {
        for(stage in listOf("unknown","awake","asleep","conflicting")) for(mask in 0..511) {
            fun bit(i:Int)=mask and (1 shl i)!=0
            yield(StateEvidence(bit(0),stage,bit(1),bit(2),bit(3),bit(4),bit(5),bit(6),bit(7),bit(8)))
        }
    }
    @Test fun stateAndScoreAgree() { for(e in cases()) {
        val a=StateFusion.likelihood(e).awakePercent; val label=StateFusion.evaluate(e)
        assertTrue(e.toString(),when {a==null->label.startsWith("unknown");a>50->label.startsWith("awake");else->label.startsWith("asleep")})
    } }
    @Test fun manualAndScoreRange() { for(e in cases()) {
        val a=StateFusion.likelihood(e).awakePercent
        assertTrue(e.toString(),if(e.manual) a==95 else a==null || a in 5..95 && a!=50)
    } }
    @Test fun conflictingClassifier() { for(e in cases()) assertTrue(e.toString(),e.manual || !(e.sleepClassifierHigh&&e.sleepClassifierLow) || StateFusion.likelihood(e).awakePercent==null) }
    @Test fun conflictingPhone() { for(e in cases()) assertTrue(e.toString(),e.manual || !(e.inactivePhone&&(e.interactiveUnlocked||e.recentUnlock)) || StateFusion.likelihood(e).awakePercent==null) }
    @Test fun noSleepDuringActivity() { for(e in cases()) {
        val a=StateFusion.likelihood(e).awakePercent
        assertTrue(e.toString(),!(e.recentSteps||e.recentUnlock||e.phoneMotion||e.interactiveUnlocked)||a==null||a>50)
    } }
    @Test fun negativeClockRejected() = assertEquals(Episode(),SleepEpisode.observe(Episode(),-2,true))
    @Test fun negativeDurationClamped() = assertEquals("0h 0m",SleepEpisode.durationText(-60000))
}
