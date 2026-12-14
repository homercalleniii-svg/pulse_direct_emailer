package com.homerallen.pulsedirectemailer

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

data class PulseSummary(
    val avgBpm: Int?, val sampleCount: Int, val sleepState: String,
    val source: String, val latestSampleIso: String, val readingType: String,
    val diagnostic: String
)
object HealthSummaryReader {
    val HEART = HealthPermission.getReadPermission(HeartRateRecord::class)
    val SLEEP = HealthPermission.getReadPermission(SleepSessionRecord::class)
    const val BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    val STEPS = HealthPermission.getReadPermission(StepsRecord::class)
    val REQUIRED_PERMISSIONS = setOf(HEART, SLEEP)
    fun backgroundSupported(client: HealthConnectClient): Boolean =
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    suspend fun getHourlySummary(context: Context, manualInteraction: Boolean = false): PulseSummary {
        val status = HealthConnectClient.getSdkStatus(context)
        if (status != HealthConnectClient.SDK_AVAILABLE) return unavailable("Health Connect unavailable (status $status).", manualInteraction)
        val client: HealthConnectClient
        val granted: Set<String>
        try {
            client = HealthConnectClient.getOrCreate(context)
            granted = client.permissionController.getGrantedPermissions()
        } catch (ex: CancellationException) { throw ex }
          catch (ex: Exception) { return unavailable("Health Connect initialization failed: ${ex.javaClass.simpleName}.", manualInteraction) }

        val now = Instant.now()
        val start = now.minus(1, ChronoUnit.HOURS)
        val notes = mutableListOf<String>()
        var avg: Int? = null
        var count = 0
        var latest: Instant? = null
        var state = "unknown"
        val baseline = mutableListOf<Long>()

        if (HEART !in granted) {
            notes.add("Heart rate read permission missing.")
        } else {
            try {
                // Query a wider interval to capture records spanning the last hour.
                var token: String? = null
                var sum = 0.0
                do {
                    val response = client.readRecords(ReadRecordsRequest(
                        recordType = HeartRateRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(now.minus(24, ChronoUnit.HOURS), now),
                        pageToken = token, ascendingOrder = false))
                    for (record in response.records) {
                        for (sample in record.samples) {
                            if (sample.time.isBefore(start) && sample.time.isAfter(now.minus(24, ChronoUnit.HOURS))) baseline.add(sample.beatsPerMinute)
                            if (!sample.time.isBefore(start) && !sample.time.isAfter(now)) {
                                sum += sample.beatsPerMinute
                                count++
                                if (latest?.let { sample.time.isAfter(it) } != false) latest = sample.time
                            }
                        }
                    }
                    token = response.pageToken
                } while (token != null)
                if (count > 0) {
                    avg = (sum / count).roundToInt()
                    notes.add("Heart rate: $count samples in last 60 min.")
                } else notes.add("No heart-rate samples synced in the preceding 60 min.")
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) {
                avg = null
                count = 0
                latest = null
                notes.add("Heart-rate query failed: ${ex.javaClass.simpleName}.")
            }
        }

        if (SLEEP !in granted) notes.add("Sleep read permission missing.")
        else {
            try {
                var token: String? = null
                var matchingSession = false
                do {
                    val response = client.readRecords(ReadRecordsRequest(
                        recordType = SleepSessionRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(now.minus(48, ChronoUnit.HOURS), now),
                        pageToken = token, ascendingOrder = false))
                    for (session in response.records) {
                        if (!session.startTime.isAfter(now) && session.endTime.isAfter(now)) {
                            matchingSession = true
                            val stage = session.stages.firstOrNull {
                                !it.startTime.isAfter(now) && it.endTime.isAfter(now)
                            }
                            state = when (stage?.stage) {
                                SleepSessionRecord.STAGE_TYPE_AWAKE,
                                SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
                                SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> "awake — confirmed"
                                SleepSessionRecord.STAGE_TYPE_SLEEPING,
                                SleepSessionRecord.STAGE_TYPE_LIGHT,
                                SleepSessionRecord.STAGE_TYPE_DEEP,
                                SleepSessionRecord.STAGE_TYPE_REM -> "asleep — confirmed"
                                else -> "unknown"
                            }
                            if (state != "unknown") break
                        }
                    }
                    token = response.pageToken
                } while (token != null && state == "unknown")
                if (state == "unknown") notes.add(if (matchingSession)
                    "No confirmed current sleep stage." else "No current sleep session synced; watch may sync sleep retrospectively.")
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) { notes.add("Sleep query failed: ${ex.javaClass.simpleName}.") }
        }
        if (manualInteraction) {
            if (state.startsWith("asleep")) notes.add("Manual interaction conflicts with synced sleep stage; prioritizing current interaction.")
            state = "awake — detected"
            notes.add("Manual send initiated on the phone.")
        } else if (state == "unknown") {
            val activity = PhoneActivity.read(context)
            notes.add(activity.note)
            if (activity.recentUnlock) {
                state = "awake — detected"
            } else if (STEPS in granted) {
                try {
                    var stepToken: String? = null
                    var steps = 0L
                    var zeroCoveredMinutes = 0L
                    do {
                        val response = client.readRecords(ReadRecordsRequest(
                            recordType = StepsRecord::class,
                            timeRangeFilter = TimeRangeFilter.between(start, now),
                            pageToken = stepToken))
                        for (record in response.records) {
                            steps += record.count
                            if (record.count == 0L && !record.startTime.isBefore(start) && !record.endTime.isAfter(now)) {
                                zeroCoveredMinutes = maxOf(zeroCoveredMinutes, java.time.Duration.between(record.startTime, record.endTime).toMinutes())
                            }
                        }
                        stepToken = response.pageToken
                    } while (stepToken != null)
                    if (steps > 0L) notes.add("Recent step data exists; not proof of current wakefulness.")
                    val hour = java.time.ZonedDateTime.now().hour
                    val overnight = hour >= 22 || hour < 8
                    val sorted = baseline.sorted()
                    val reference = sorted.takeIf { it.size >= 20 }?.let { it[it.size / 2] }
                    val recentPulse = latest?.isAfter(now.minus(15, ChronoUnit.MINUTES)) == true
                    if (activity.inactiveFor90Minutes && overnight && steps == 0L && zeroCoveredMinutes >= 45L &&
                        count >= 10 && recentPulse && avg != null && reference != null && avg <= reference - 5L) {
                        state = "asleep — estimated"
                        notes.add("Low-confidence estimate: overnight locked screen, observed zero-step interval and pulse below recent median. Not a measured sleep stage.")
                    }
                } catch (ex: CancellationException) { throw ex }
                  catch (ex: Exception) { notes.add("Step query failed: ${ex.javaClass.simpleName}.") }
            } else notes.add("Optional steps read permission missing; sleep estimate disabled.")
        }
        try {
            notes.add(if (!backgroundSupported(client)) "Background health access not supported on this device."
                else if (BACKGROUND !in granted) "Background health read permission missing."
                else "Background health read permission granted.")
        } catch (ex: Exception) { notes.add("Background capability could not be checked.") }
        return PulseSummary(avg, count, state, "Health Connect", latest?.toString() ?: "none",
            if (avg != null) "hourly average" else "unavailable", notes.joinToString("\n"))
    }
    private fun unavailable(reason: String, manual: Boolean) =
        PulseSummary(null, 0, if (manual) "awake — detected" else "unknown", "Health Connect", "none", "unavailable", reason)
}
