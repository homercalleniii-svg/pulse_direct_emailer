package com.homerallen.pulsedirectemailer

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

data class PulseSummary(
    val avgBpm: Int?, val sampleCount: Int, val sleepState: String,
    val source: String, val latestSampleIso: String, val readingType: String,
    val diagnostic: String,
    val avgSpo2: Double? = null,
    val spo2Count: Int = 0,
    val likelihood: Likelihood = Likelihood(null, "Insufficient evidence"),
    val wakeEvidenceWall: Long = 0L,
    val pulseCoverage: PulseCoverage? = null,
    val windowEnd: Instant? = null,
    val dataOrigins: Set<String> = emptySet(),
    val pollStats: PollStats? = null,
    val historySource:String?=null,
    val historyMinutes:Int=0,
    val latestHeart:MetricPoint?=null,
    val peakHeart:Int?=null,
    val oxygenLatestWall:Long?=null,
    val stateObservedWall:Long?=null,
    val recovery:RecoverySnapshot?=null
)
object HealthSummaryReader {
    val HEART = HealthPermission.getReadPermission(HeartRateRecord::class)
    val SLEEP = HealthPermission.getReadPermission(SleepSessionRecord::class)
    const val BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    val STEPS = HealthPermission.getReadPermission(StepsRecord::class)
    val OXYGEN = HealthPermission.getReadPermission(OxygenSaturationRecord::class)
    val REQUIRED_PERMISSIONS = setOf(HEART, SLEEP)
    fun backgroundSupported(client: HealthConnectClient): Boolean =
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    suspend fun getHourlySummary(context: Context, manualInteraction: Boolean = false): PulseSummary {
        val status = HealthConnectClient.getSdkStatus(context)
        if (status != HealthConnectClient.SDK_AVAILABLE) return unavailable(context,"Health Connect unavailable (status $status).", manualInteraction)
        val client: HealthConnectClient
        val granted: Set<String>
        try {
            client = HealthConnectClient.getOrCreate(context)
            granted = client.permissionController.getGrantedPermissions()
        } catch (ex: CancellationException) { throw ex }
          catch (ex: Exception) { return unavailable(context,"Health Connect initialization failed: ${ex.javaClass.simpleName}.", manualInteraction) }

        val now = Instant.now()
        val start = now.minus(1, ChronoUnit.HOURS)
        val notes = mutableListOf<String>()
        val localZone = java.time.ZoneId.systemDefault()
        val hrOrigins = mutableSetOf<String>()
        val oxygenOrigins = mutableSetOf<String>()
        notes.add("Measurement window: ${start.atZone(localZone)} to ${now.atZone(localZone)}.")
        var avg: Int? = null
        var count = 0
        var latest: Instant? = null
        var state = "unknown"
        val baseline = mutableListOf<Long>()
        val hourly = sortedMapOf<Instant, MutableList<Long>>()
        val heartPoints=mutableListOf<MetricPoint>()
        val oxygenPoints=mutableListOf<MetricPoint>()

        if (HEART !in granted) {
            notes.add("Heart rate read permission missing.")
        } else {
            try {
                // Query a wider interval to capture records spanning the last hour.
                var token: String? = null
                do {
                    val response = client.readRecords(ReadRecordsRequest(
                        recordType = HeartRateRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(now.minus(24, ChronoUnit.HOURS), now),
                        pageToken = token, ascendingOrder = false))
                    for (record in response.records) {
                        for (sample in record.samples) {
                            if (sample.beatsPerMinute in 1L..300L && sample.time.isBefore(start) && sample.time.isAfter(now.minus(24, ChronoUnit.HOURS))) {
                                baseline.add(sample.beatsPerMinute)
                                heartPoints.add(MetricPoint("HR",sample.time.toEpochMilli(),sample.beatsPerMinute.toDouble(),record.metadata.dataOrigin.packageName))
                            }
                            if (!sample.time.isBefore(start) && !sample.time.isAfter(now)) {
                                if (sample.beatsPerMinute in 1L..300L) {
                                    hourly.getOrPut(sample.time) { mutableListOf() }.add(sample.beatsPerMinute)
                                    hrOrigins.add(record.metadata.dataOrigin.packageName)
                                    heartPoints.add(MetricPoint("HR",sample.time.toEpochMilli(),sample.beatsPerMinute.toDouble(),record.metadata.dataOrigin.packageName))
                                }
                            }
                        }
                    }
                    token = response.pageToken
                } while (token != null)
                count = hourly.size
                if (count > 0) {
                    avg = hourly.values.map { it.average() }.average().roundToInt()
                    latest = hourly.lastKey()
                    val age = java.time.Duration.between(latest,now).toMinutes()
                    val span = java.time.Duration.between(hourly.firstKey(),hourly.lastKey()).toMinutes()
                    notes.add("Heart rate: $count distinct sample times in last 60 min; latest ${latest!!.atZone(localZone)}, $age min old; sample span $span min. Sample-weighted mean, not continuous monitoring. Data origins: ${hrOrigins.sorted().joinToString()}.")
                    if (age >= 10) notes.add("Pulse too old for current-state corroboration.")
                } else notes.add("No heart-rate samples synced in the preceding 60 min.")
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) {
                avg = null
                count = 0
                latest = null
                hourly.clear()
                baseline.clear()
                heartPoints.clear()
                notes.add("Heart-rate query failed: ${ex.javaClass.simpleName}.")
            }
        }

        if (SLEEP !in granted) notes.add("Sleep read permission missing.")
        else {
            try {
                var token: String? = null
                var matchingSession = false
                val reportedStages = mutableSetOf<String>()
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
                            val reported = when (stage?.stage) {
                                SleepSessionRecord.STAGE_TYPE_AWAKE,
                                SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
                                SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> "awake — confirmed"
                                SleepSessionRecord.STAGE_TYPE_SLEEPING,
                                SleepSessionRecord.STAGE_TYPE_LIGHT,
                                SleepSessionRecord.STAGE_TYPE_DEEP,
                                SleepSessionRecord.STAGE_TYPE_REM -> "asleep — confirmed"
                                else -> "unknown"
                            }
                            if (reported != "unknown") reportedStages.add(reported)
                        }
                    }
                    token = response.pageToken
                } while (token != null)
                state = if (reportedStages.size > 1) "conflicting" else reportedStages.firstOrNull() ?: "unknown"
                if (state == "conflicting") notes.add("Conflicting wearable sleep stages; abstaining.")
                if (state == "unknown") notes.add(if (matchingSession)
                    "No confirmed current sleep stage." else "No current sleep session synced; watch may sync sleep retrospectively.")
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) { state = "unknown"; notes.add("Sleep query failed: ${ex.javaClass.simpleName}.") }
        }
        var avgSpo2: Double? = null
        var spo2Count = 0
        var oxygenLatestWall:Long?=null
        if (OXYGEN in granted) {
            try {
                val oxygen = sortedMapOf<Instant, MutableList<Double>>()
                var token: String? = null
                do {
                    val response = client.readRecords(ReadRecordsRequest(
                        recordType = OxygenSaturationRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(start, now),
                        pageToken = token))
                    for (record in response.records) {
                        val percent = record.percentage.value
                        if (!record.time.isBefore(start) && !record.time.isAfter(now) &&
                            percent.isFinite() && percent > 0.0 && percent <= 100.0) {
                            oxygen.getOrPut(record.time) { mutableListOf() }.add(percent)
                            oxygenOrigins.add(record.metadata.dataOrigin.packageName)
                            oxygenPoints.add(MetricPoint("O2",record.time.toEpochMilli(),percent,record.metadata.dataOrigin.packageName))
                        }
                    }
                    token = response.pageToken
                } while (token != null)
                spo2Count = oxygen.size
                if (spo2Count > 0) {
                    avgSpo2 = oxygen.values.map { it.average() }.average()
                    oxygenLatestWall=oxygen.lastKey().toEpochMilli()
                    notes.add("SpO2: $spo2Count distinct readings in preceding hour; last ${oxygen.lastKey().atZone(localZone)}, ${java.time.Duration.between(oxygen.lastKey(),now).toMinutes()} min old. Sample mean, not continuous oxygen monitoring. Data origins: ${oxygenOrigins.sorted().joinToString()}.")
                } else notes.add("SpO2 unavailable: no synced oxygen readings in preceding hour.")
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) { notes.add("SpO2 query failed: ${ex.javaClass.simpleName}.") }
        } else notes.add("Blood oxygen read permission missing.")
        val activity = PhoneActivity.read(context)
        notes.add(activity.note)
        val classifier = SleepSignal.read(context)
        notes.add(classifier.note)
        var recentSteps = false
        if (STEPS in granted) {
            try {
                var token: String? = null
                val tenMinutesAgo = now.minus(10, ChronoUnit.MINUTES)
                do {
                    val response = client.readRecords(ReadRecordsRequest(
                        recordType = StepsRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(tenMinutesAgo, now),
                        pageToken = token))
                    // Do not infer current walking from a record covering a long interval.
                    recentSteps = recentSteps || response.records.any {
                        it.count >= 20L && !it.startTime.isBefore(tenMinutesAgo) && !it.endTime.isAfter(now) &&
                            it.endTime.isAfter(now.minus(5, ChronoUnit.MINUTES))
                    }
                    token = response.pageToken
                } while (token != null)
                notes.add(if (recentSteps) "Recent step activity detected (not proof of current wakefulness)."
                    else "No qualifying recent step record; missing steps are not proof of inactivity.")
            } catch (ex: CancellationException) { throw ex }
              catch (ex: Exception) { notes.add("Step query failed: ${ex.javaClass.simpleName}.") }
        } else notes.add("Optional steps read permission missing.")
        val reference = baseline.sorted().takeIf { it.size >= 20 }?.let { it[it.size / 2] }
        val coverage = PulseCoverageRules.assess(now,hourly.keys)
        val lowerPulse = coverage.adequate && avg != null && reference != null && avg <= reference - 5L
        val evidence = StateEvidence(
            manual = manualInteraction, reportedStage = state, recentUnlock = activity.recentUnlock,
            inactivePhone = activity.inactiveFor90Minutes, recentSteps = recentSteps,
            sleepClassifierHigh = classifier.high, sleepClassifierLow = classifier.low,
            lowerRecentPulse = lowerPulse, phoneMotion = classifier.motion, interactiveUnlocked = activity.interactiveUnlocked)
        notes.add("Pulse corroboration: fresh=${coverage.fresh}, actual sample span=${coverage.spanMinutes} min, largest internal gap=${coverage.maxGapMinutes} min, coverage adequate=${coverage.adequate}, count=$count, reference median=${reference ?: "N/A"}, reduced pulse=$lowerPulse. Oxygen not a state classifier input.")
        state = StateFusion.evaluate(evidence)
        val likelihood = StateFusion.likelihood(evidence)
        // Use new timestamped phone activity, or a current wearable awake stage as a repeated current observation.
        val wakeEvidence = if (manualInteraction) 0L else if (activity.recentUnlock) activity.lastActivityWall else if (state.startsWith("awake — wearable")) now.toEpochMilli() else 0L
        notes.add("Sustained-wake evidence: " + if(wakeEvidence>0) "qualifying timed activity or wearable awake stage" else "no qualifying timed evidence; movement/pulse/oxygen alone do not count.")
        notes.add("State inference: ${likelihood.label()}. Reason: ${likelihood.reason}. Percent is a coarse uncalibrated heuristic, not a clinical probability. SpO2 is not used to infer sleep.")
        if (manualInteraction) notes.add("Manual send initiated on phone.")
        try {
            notes.add(if (!backgroundSupported(client)) "Background health access not supported on this device."
                else if (BACKGROUND !in granted) "Background health read permission missing."
                else "Background health read permission granted.")
        } catch (ex: Exception) { notes.add("Background capability could not be checked.") }
        MetricHistory.save(context,heartPoints+oxygenPoints+listOfNotNull(likelihood.awakePercent?.let{MetricPoint("STATE",now.toEpochMilli(),it.toDouble(),if(manualInteraction)"Manual state estimate" else "State fusion estimate")}))
        return MetricHistory.enrich(context,PulseSummary(avg, count, state, "Health Connect", latest?.toString() ?: "none",
            if (avg != null) "hourly average" else "unavailable", notes.joinToString("\n"), avgSpo2, spo2Count, likelihood, wakeEvidence, coverage, now, hrOrigins + oxygenOrigins,oxygenLatestWall=oxygenLatestWall,stateObservedWall=now.toEpochMilli())).also{MetricHistory.logSummary(context,it,"Health query")}
    }
    internal fun unavailable(context: Context, reason: String, manual: Boolean): PulseSummary {
        val phone = PhoneActivity.read(context)
        val classifier = SleepSignal.read(context)
        val e = StateEvidence(manual=manual,recentUnlock=phone.recentUnlock,inactivePhone=phone.inactiveFor90Minutes,sleepClassifierHigh=classifier.high,sleepClassifierLow=classifier.low,phoneMotion=classifier.motion,interactiveUnlocked=phone.interactiveUnlocked)
        val likelihood = StateFusion.likelihood(e)
        return MetricHistory.enrich(context,PulseSummary(null,0,StateFusion.evaluate(e),"Health Connect","none","unavailable",listOf(reason,phone.note,classifier.note,"State inference: ${likelihood.label()}; ${likelihood.reason}. Health signals unavailable.").joinToString("\n"),likelihood=likelihood,wakeEvidenceWall=if(!manual && phone.recentUnlock)phone.lastActivityWall else 0L,stateObservedWall=System.currentTimeMillis())).also{MetricHistory.logSummary(context,it,"Unavailable health query")}
    }
}
