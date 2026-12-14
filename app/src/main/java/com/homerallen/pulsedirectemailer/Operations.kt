package com.homerallen.pulsedirectemailer
import android.content.Context
import android.os.PowerManager
import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.health.connect.client.HealthConnectClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
object Operations {
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_operations",Context.MODE_PRIVATE)
    fun stamp(c:Context,key:String,value:Long=System.currentTimeMillis()) { prefs(c).edit().putLong(key,value).apply() }
    fun note(c:Context,key:String,value:String) { prefs(c).edit().putString(key,value).apply() }
    fun recordSend(c:Context,kind:String,outcome:String,success:Boolean) {
        val p=prefs(c);val now=System.currentTimeMillis()
        val edit=p.edit().putLong("last_attempt",now).putString("attempt_kind",kind).putString("attempt_result",outcome)
        if(success) { edit.putLong("last_success",now).putString("success_kind",kind); if(kind=="Scheduled") edit.putLong("last_scheduled_success",now) }
        edit.apply()
    }
    private fun format(t:Long):String=if(t<=0) "Not recorded" else Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, HH:mm:ss z"))
    suspend fun describe(c:Context):String {
        val p=prefs(c);val now=System.currentTimeMillis();val enabled=PulseSchedule.enabled(c);val slot=p.getLong("next_alarm",0)
        val observing=enabled||SleepAlerts.enabled(c)
        val work=try {
            withContext(Dispatchers.IO) {
                val jobs=WorkManager.getInstance(c).getWorkInfosForUniqueWork("pulse_sleep_observations").get(3,TimeUnit.SECONDS)
                jobs.filter{!it.state.isFinished}.map{it.state.name}.distinct().joinToString().ifEmpty{"No active work registered"}
            }
        } catch(e:CancellationException){throw e} catch(_:Exception){"WorkManager status unavailable"}
        val queued=try {
            withContext(Dispatchers.IO) {
                WorkManager.getInstance(c).getWorkInfosByTag("pulse_fixed_slot").get(3,TimeUnit.SECONDS).count{!it.state.isFinished}.toString()
            }
        } catch(e:CancellationException){throw e} catch(_:Exception){"Unknown"}
        val background=try {
            if(HealthConnectClient.getSdkStatus(c)!=HealthConnectClient.SDK_AVAILABLE) "Health Connect unavailable"
            else {val client=HealthConnectClient.getOrCreate(c);if(!HealthSummaryReader.backgroundSupported(client)) "Unsupported" else if(HealthSummaryReader.BACKGROUND in client.permissionController.getGrantedPermissions()) "Granted" else "Not granted"}
        } catch(e:CancellationException){throw e} catch(_:Exception){"Unknown"}
        val battery=if(c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)) "Exempt from battery optimization" else "Not exempt; Android may delay work"
        val completed=p.getLong("observation_complete",0)
        return listOf(
            "Automatic reports: "+OperationsRules.alarmStatus(enabled,slot,now),
            "Next recorded alarm: "+if(enabled)format(slot) else "Off",
            "Alarm registration: "+(p.getString("alarm_result","Not recorded")?:"Not recorded"),
            "Last alarm callback: "+format(p.getLong("alarm_callback",0)),
            "Last scheduled worker start: "+format(p.getLong("scheduled_start",0)),
            "Pending scheduled jobs: $queued",
            "Sleep alerts: "+if(SleepAlerts.enabled(c)) "Enabled" else "Off",
            "Sleep/wake observations: "+OperationsRules.heartbeatStatus(observing,completed,now),
            "Observation work: "+if(observing)work else "Off",
            "Observation target: every 15 min (best effort)",
            "Last observation start: "+format(p.getLong("observation_start",0)),
            "Last completed observation: "+format(completed),
            "Background health access: $background",
            "Battery: $battery",
            "Last send attempt: "+format(p.getLong("last_attempt",0))+" • "+p.getString("attempt_kind","—")+" • "+p.getString("attempt_result","—"),
            "Last successful send: "+format(p.getLong("last_success",0))+" • "+p.getString("success_kind","—"),
            "Last successful scheduled send: "+format(p.getLong("last_scheduled_success",0)),
            "Registration is not proof of execution. Android can delay alarms and jobs."
        ).joinToString("\n")
    }
}
