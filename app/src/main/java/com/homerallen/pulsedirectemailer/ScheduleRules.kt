package com.homerallen.pulsedirectemailer
import java.time.*
object ScheduleRules {
    const val MAX_LATENESS_MS=60*60_000L
    fun current(enabled:Boolean,slot:Long,generation:Long,currentGeneration:Long,now:Long):Boolean = enabled && generation==currentGeneration && slot>0L && now-slot in 0L..MAX_LATENESS_MS
    // Nonexistent spring-forward time is skipped; repeated fall-back time runs once.
    fun next(now:ZonedDateTime,times:List<LocalTime>):ZonedDateTime? = (0L..1L).flatMap { offset ->
        times.mapNotNull { t ->
            val local = now.toLocalDate().plusDays(offset).atTime(t)
            val offsets = now.zone.rules.getValidOffsets(local)
            offsets.firstOrNull()?.let { ZonedDateTime.ofLocal(local,now.zone,it) }
        }
    }.filter { it.isAfter(now) }.minByOrNull { it.toInstant() }
}
