package com.homerallen.pulsedirectemailer
import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.*

object RecoveryReader {
    val HRV=HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class)
    val RESTING=HealthPermission.getReadPermission(RestingHeartRateRecord::class)
    private suspend fun <T> optional(block:suspend()->T):T?=try{withTimeoutOrNull(2500L){block()}}catch(e:CancellationException){throw e}catch(_:Exception){null}
    suspend fun collect(c:Context):RecoverySnapshot?=coroutineScope {
        if(HealthConnectClient.getSdkStatus(c)!=HealthConnectClient.SDK_AVAILABLE)return@coroutineScope null
        val client=HealthConnectClient.getOrCreate(c)
        val granted=optional{client.permissionController.getGrantedPermissions()}?:return@coroutineScope null
        val now=Instant.now();val wall=now.toEpochMilli();val zone=ZoneId.systemDefault()
        val nightJob=async {
            if(HealthSummaryReader.SLEEP !in granted)null else optional {
                val sessions=mutableListOf<NightSession>();var token:String?=null
                do {
                    val r=client.readRecords(ReadRecordsRequest(recordType=SleepSessionRecord::class,timeRangeFilter=TimeRangeFilter.between(now.minusSeconds(7*86400),now),pageToken=token))
                    for(s in r.records) {
                        sessions.add(NightSession(s.startTime.toEpochMilli(),s.endTime.toEpochMilli(),s.stages.map{st->
                            val asleep=when(st.stage){
                                SleepSessionRecord.STAGE_TYPE_SLEEPING, SleepSessionRecord.STAGE_TYPE_LIGHT, SleepSessionRecord.STAGE_TYPE_DEEP, SleepSessionRecord.STAGE_TYPE_REM->true
                                SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED->false
                                else->null
                            }
                            SleepSlice(st.startTime.toEpochMilli(),st.endTime.toEpochMilli(),asleep)
                        },s.metadata.dataOrigin.packageName))
                    }
                    token=r.pageToken
                }while(token!=null)
                sessions.mapNotNull{RecoveryRules.night(listOf(it),wall,zone)}
            }
        }
        val hrvJob=async {
            if(HRV !in granted)null else optional {
                val points=mutableListOf<MetricPoint>();var token:String?=null
                do {
                    val r=client.readRecords(ReadRecordsRequest(recordType=HeartRateVariabilityRmssdRecord::class,timeRangeFilter=TimeRangeFilter.between(now.minusSeconds(7*86400),now),pageToken=token))
                    for(v in r.records)points.add(MetricPoint("HRV",v.time.toEpochMilli(),v.heartRateVariabilityMillis,v.metadata.dataOrigin.packageName))
                    token=r.pageToken
                }while(token!=null)
                MetricHistory.save(c,points)
                RecoveryRules.signal((points+MetricHistory.history(c,wall).filter{it.metric=="HRV"}).distinctBy{it.source to it.time},wall,zone)
            }
        }
        val restJob=async {
            if(RESTING !in granted)null else optional {
                val points=mutableListOf<MetricPoint>();var token:String?=null
                do {
                    val r=client.readRecords(ReadRecordsRequest(recordType=RestingHeartRateRecord::class,timeRangeFilter=TimeRangeFilter.between(now.minusSeconds(7*86400),now),pageToken=token))
                    for(v in r.records)points.add(MetricPoint("RHR",v.time.toEpochMilli(),v.beatsPerMinute.toDouble(),v.metadata.dataOrigin.packageName))
                    token=r.pageToken
                }while(token!=null)
                MetricHistory.save(c,points)
                RecoveryRules.signal((points+MetricHistory.history(c,wall).filter{it.metric=="RHR"}).distinctBy{it.source to it.time},wall,zone)
            }
        }
        val liveNights=nightJob.await().orEmpty()
        val liveNight=liveNights.maxWithOrNull(compareBy<NightRecovery>{it.end}.thenBy{if(it.quality!=null)1 else 0})
        val cachedNight=if(HealthSummaryReader.SLEEP in granted) MetricHistory.cachedNight(c,wall) else null
        val night=RecoveryRules.chooseNight(liveNight,cachedNight,wall)
        val anchor=EnergyModel.anchor(night,wall,zone)
        val steps=if(anchor!=null && anchor<wall && HealthSummaryReader.STEPS in granted) optional{
            client.aggregate(AggregateRequest(metrics=setOf(StepsRecord.COUNT_TOTAL),timeRangeFilter=TimeRangeFilter.between(Instant.ofEpochMilli(anchor),now)))[StepsRecord.COUNT_TOTAL]
        } else null
        val history=MetricHistory.history(c,wall)
        val hrv=hrvJob.await()?:if(HRV in granted)RecoveryRules.signal(history.filter{it.metric=="HRV"},wall,zone) else null
        val resting=restJob.await()?:if(RESTING in granted)RecoveryRules.signal(history.filter{it.metric=="RHR"},wall,zone) else null
        EnergyModel.estimate(night,liveNights+listOfNotNull(cachedNight),steps,hrv,resting,history.filter{HealthSummaryReader.HEART in granted||it.source.startsWith("BLE")},wall,zone)
    }
}
