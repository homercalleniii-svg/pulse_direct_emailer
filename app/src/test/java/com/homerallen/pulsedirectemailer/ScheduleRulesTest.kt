package com.homerallen.pulsedirectemailer
import java.time.*
import org.junit.Assert.*
import org.junit.Test
class ScheduleRulesTest {
    private val z=ZoneId.of("America/New_York")
    private val times=listOf(2,6,10,14,18,22).map { LocalTime.of(it,1) }
    private fun at(s:String)=LocalDateTime.parse(s).atZone(z)
    @Test fun normalNext() = assertEquals(LocalTime.of(10,1),ScheduleRules.next(at("2026-12-14T10:00"),times)?.toLocalTime())
    @Test fun strictFuture() = assertEquals(LocalTime.of(14,1),ScheduleRules.next(at("2026-12-14T10:01"),times)?.toLocalTime())
    @Test fun midnight() = assertEquals(LocalDate.of(2026,12,15),ScheduleRules.next(at("2026-12-14T23:00"),times)?.toLocalDate())
    @Test fun springGap() = assertEquals(LocalTime.of(6,1),ScheduleRules.next(at("2026-03-08T01:00"),times)?.toLocalTime())
    @Test fun onlySkippedSlot() = assertEquals(LocalDate.of(2026,3,9),ScheduleRules.next(at("2026-03-08T01:00"),listOf(LocalTime.of(2,1)))?.toLocalDate())
    @Test fun fallOverlapOnce() = assertEquals(LocalDate.of(2026,11,2),ScheduleRules.next(at("2026-11-01T01:45"),listOf(LocalTime.of(1,30)))?.toLocalDate())
    @Test fun emptySchedule() = assertNull(ScheduleRules.next(at("2026-12-14T10:00"),emptyList()))
    @Test fun eligibilityMatrix() {
        for(enabled in listOf(false,true))for(g in listOf(-1L,0L,1L))for(delta in listOf(-1L,0L,1L,3599999L,3600000L,3600001L))
            assertEquals(enabled&&g==0L&&delta in 0..3600000,ScheduleRules.current(enabled,10000000L,g,0,10000000L+delta))
    }
}
