package com.homerallen.pulsedirectemailer
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
object MetricPoller {
    private fun missing(s:PulseSummary)=BriefingRules.missing(s,System.currentTimeMillis())
    // Read-only polling: cannot force a wearable or Garmin Connect to publish new samples.
    suspend fun collect(c:Context,manual:Boolean=false,initial:PulseSummary?=null,windowMs:Long=MetricPollRules.WINDOW_MS,minimumSyncMs:Long=0L,guard:()->Boolean={true}):PulseSummary = coroutineScope {
        val start=SystemClock.elapsedRealtime()
        val direct=launch { DirectHeart.collect(c) }
        var latest=initial
        var recovery:RecoverySnapshot?=null
        var recoveryReads=0
        var attempts=0
        var timeouts=0
        val budget=windowMs.coerceIn(1L,ManualSyncRules.SYNC_MS)
        withTimeoutOrNull(budget) {
            while(guard()) {
                currentCoroutineContext().ensureActive()
                attempts++
                val result=withTimeoutOrNull(MetricPollRules.QUERY_TIMEOUT_MS) { HealthSummaryReader.getHourlySummary(c,manual) }
                if(result!=null) latest=result else timeouts++
                val nextRecovery=try{withTimeoutOrNull(6500L){RecoveryReader.collect(c)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){null}
                if(nextRecovery!=null){recovery=nextRecovery;recoveryReads++}
                val elapsed=SystemClock.elapsedRealtime()-start
                if(SyncEnergyRules.ready(latest?.let{missing(it).isEmpty()}==true,recovery,elapsed,minimumSyncMs,recoveryReads) || elapsed>=budget) break
                delay((budget-elapsed).coerceIn(0L,MetricPollRules.INTERVAL_MS))
            }
        }
        currentCoroutineContext().ensureActive()
        direct.cancelAndJoin()
        val snapshot=latest ?: HealthSummaryReader.unavailable(c,"No completed Health Connect query during pre-send polling.",manual)
        if(recovery==null && guard()) recovery=try { withTimeoutOrNull(6500L){RecoveryReader.collect(c)} } catch(e:kotlinx.coroutines.CancellationException){throw e} catch(_:Exception){null}
        val result=MetricHistory.enrich(c,snapshot.copy(windowEnd=java.time.Instant.now(),recovery=recovery))
        val missing=missing(result)+if(result.recovery?.energy==null)listOf("energy inputs") else emptyList()
        val elapsed=SystemClock.elapsedRealtime()-start
        result.copy(pollStats=PollStats(elapsed,attempts,timeouts,missing),diagnostic=result.diagnostic+"\nPre-send sensor polling: ${elapsed/1000.0}s; $attempts queries started; $timeouts query timeouts. "+
            if(missing.isEmpty()) "Requested metrics available." else "Still missing or stale: ${missing.joinToString()}. Report uses latest completed snapshot; no invented readings.").also{MetricHistory.logSummary(c,it,"Acquisition complete")}
    }
}
