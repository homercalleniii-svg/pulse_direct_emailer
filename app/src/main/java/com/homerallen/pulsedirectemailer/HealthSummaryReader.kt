package com.homerallen.pulsedirectemailer
import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

data class PulseSummary(
    val avgBpm: Int, val sampleCount: Int, val sleepState: String,
    val source: String, val latestSampleIso: String, val readingType: String
)
object HealthSummaryReader {
    val REQUIRED_PERMISSIONS = setOf(
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class)
    )
    suspend fun getHourlySummary(context: Context): PulseSummary? {
        val cfg = MailPrefs.load(context)
        val status = HealthConnectClient.getSdkStatus(context)
        if (status == HealthConnectClient.SDK_AVAILABLE) {
            try {
                val client = HealthConnectClient.getOrCreate(context)
                val granted = client.permissionController.getGrantedPermissions()
                if (granted.containsAll(REQUIRED_PERMISSIONS)) {
                    val now = Instant.now()
                    val oneHourAgo = now.minus(1, ChronoUnit.HOURS)
                    val hrResponse = client.readRecords(ReadRecordsRequest(
                        recordType = HeartRateRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(oneHourAgo, now),
                        ascendingOrder = false))
                    val samplesInHour = hrResponse.records.flatMap { it.samples }
                        .filter { !it.time.isBefore(oneHourAgo) && !it.time.isAfter(now) }
                    var sleepState = "unknown"
                    try {
                        val sleepResponse = client.readRecords(ReadRecordsRequest(
                            recordType = SleepSessionRecord::class,
                            timeRangeFilter = TimeRangeFilter.between(now.minus(24, ChronoUnit.HOURS), now),
                            ascendingOrder = false))
                        val activeSleep = sleepResponse.records.any { session ->
                            !session.startTime.isAfter(now) && !session.endTime.isBefore(now)
                        }
                        if (activeSleep) sleepState = "sleeping"
                    } catch (_: Exception) { sleepState = "unknown" }
                    if (samplesInHour.isNotEmpty()) {
                        val avg = samplesInHour.map { it.beatsPerMinute.toDouble() }.average().roundToInt()
                        val latestSample = samplesInHour.maxByOrNull { it.time }!!
                        return PulseSummary(avg, samplesInHour.size, sleepState,
                            "${cfg.deviceLabel} (Health Connect 1h)", latestSample.time.toString(), "hourly average")
                    }
                    val fallbackHr = client.readRecords(ReadRecordsRequest(
                        recordType = HeartRateRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(now.minus(12, ChronoUnit.HOURS), now),
                        ascendingOrder = false, pageSize = 1))
                    val latestSample = fallbackHr.records.firstOrNull()?.samples?.maxByOrNull { it.time }
                    if (latestSample != null) {
                        return PulseSummary(latestSample.beatsPerMinute.toInt(), 1, sleepState,
                            "${cfg.deviceLabel} (Latest HC)", latestSample.time.toString(), "last recorded reading")
                    }
                }
            } catch (ex: kotlinx.coroutines.CancellationException) { throw ex }
              catch (_: Exception) { }
        }
        return if (cfg.fallbackBpm > 0) PulseSummary(cfg.fallbackBpm, 0, "unknown",
            "${cfg.deviceLabel} (manual fallback)", "not measured", "manual fallback") else null
    }
}
