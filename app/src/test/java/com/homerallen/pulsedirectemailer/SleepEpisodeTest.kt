package com.homerallen.pulsedirectemailer
import org.junit.Assert.*
import org.junit.Test
class SleepEpisodeTest {
    private val m = 60_000L
    private fun observe(vararg minutes: Int): Episode = minutes.fold(Episode()) { old,t -> SleepEpisode.observe(old,t*m,true) }
    @Test fun exactHourNotYetDue() = assertFalse(observe(0,15,30,45,60).due)
    @Test fun moreThanHourDue() = assertTrue(observe(0,15,30,45,60,75).due)
    @Test fun oneAlertPerSpan() = assertFalse(observe(0,15,30,45,60,75).copy(sent=true).due)
    @Test fun unknownResets() = assertEquals(Episode(),SleepEpisode.observe(observe(0,15),30*m,false))
    @Test fun gapResets() = assertEquals(50*m,observe(0,15,50).start)
    @Test fun interruptionResets() = assertEquals(30*m,SleepEpisode.observe(observe(0,15),30*m,true,true).start)
    @Test fun clockRollbackResets() = assertEquals(5*m,SleepEpisode.observe(observe(0,15),5*m,true).start)
    @Test fun durationFormat() = assertEquals("1h 15m",SleepEpisode.durationText(75*m))
}
