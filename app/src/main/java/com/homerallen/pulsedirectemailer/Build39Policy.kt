package com.homerallen.pulsedirectemailer

import java.time.Instant
import java.time.ZoneId

data class HydrationSettings(val glassMl: Int = 237, val targetMl: Int = 1896) {
    // UI convenience defaults, not medical recommendations.
    fun valid(): Boolean = glassMl in 1..5000 && targetMl in 1..20000
}

enum class DispatchDecision { HOLD, CANCEL, EXPIRED, REVIEW, SEND }

data class QueuedBriefingKey(val id: String, val recipientId: String, val scheduledAt: Long)

object Build39Policy {
    fun waterTotal(volumesMl: List<Int>): Long? =
        if (volumesMl.any { it !in 1..5000 }) null else volumesMl.sumOf { it.toLong() }

    fun localDay(epochMs: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().toString()

    // Pure eligibility rule only. The caller must atomically recheck live consent,
    // recipient identity, field allowlist and pause before handing data to transport.
    // Persistent queue, encryption, message identity and transport outcome are separate.
    fun dispatch(
        paused: Boolean,
        recipientAuthorized: Boolean,
        online: Boolean,
        collectedDuringPause: Boolean,
        scheduledAt: Long,
        now: Long,
        retryWindowMs: Long
    ): DispatchDecision {
        if (!recipientAuthorized) return DispatchDecision.CANCEL
        if (retryWindowMs <= 0 || scheduledAt < 0 || now < 0) return DispatchDecision.REVIEW
        if (now < scheduledAt || paused) return DispatchDecision.HOLD
        if (now - scheduledAt >= retryWindowMs) return DispatchDecision.EXPIRED
        if (collectedDuringPause) return DispatchDecision.REVIEW
        if (!online) return DispatchDecision.HOLD
        return DispatchDecision.SEND
    }

    fun ordered(queue: List<QueuedBriefingKey>): List<QueuedBriefingKey> =
        queue.sortedWith(compareBy<QueuedBriefingKey> { it.scheduledAt }.thenBy { it.id }.thenBy { it.recipientId })
            .distinctBy { it.id to it.recipientId }
}
