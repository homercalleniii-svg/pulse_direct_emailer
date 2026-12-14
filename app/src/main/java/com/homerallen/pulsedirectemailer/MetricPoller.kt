package com.homerallen.pulsedirectemailer
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
object MetricPoller {
    private fun missing(s:PulseSummary)=MetricPollRules.missing(s.avgBpm!=null,s.pulseCoverage?.fresh==true,s.avgSpo2!=null,s.likelihood.awakePercent!=null)
    // Read-only polling: cannot force a wearable or Garmin Connect to publish new samples.
    suspend fun collect(c:Context,manual:Boolean=false,initial:PulseSummary?=null,guard:()->Boolean={true}):PulseSummary {
        val start=SystemClock.elapsedRealtime()
        var latest=initial
        var attempts=0
        var timeouts=0
        withTimeoutOrNull(MetricPollRules.WINDOW_MS) {
            while(guard()) {
                currentCoroutineContext().ensureActive()
                attempts++
                val result=withTimeoutOrNull(MetricPollRules.QUERY_TIMEOUT_MS) { HealthSummaryReader.getHourlySummary(c,manual) }
                if(result!=null) latest=result else timeouts++
                val elapsed=SystemClock.elapsedRealtime()-start
                if(latest?.let{missing(it).isEmpty()}==true || elapsed>=MetricPollRules.WINDOW_MS) break
                delay(MetricPollRules.nextDelay(elapsed))
            }
        }
        currentCoroutineContext().ensureActive()
        val result=latest ?: HealthSummaryReader.unavailable(c,"No completed Health Connect query during pre-send polling.",manual)
        val missing=missing(result)
        val elapsed=SystemClock.elapsedRealtime()-start
        return result.copy(pollStats=PollStats(elapsed,attempts,timeouts,missing),diagnostic=result.diagnostic+"\nPre-send sensor polling: ${elapsed/1000.0}s; $attempts queries started; $timeouts query timeouts. "+
            if(missing.isEmpty()) "Requested metrics available." else "Still missing or stale: ${missing.joinToString()}. Report uses latest completed snapshot; no invented readings.")
    }
}
