package com.homerallen.pulsedirectemailer
import android.app.Activity
import android.content.Context
import androidx.work.*
import java.util.UUID
import java.util.concurrent.TimeUnit

object ManualGarminBriefing {
    const val PACKAGE="com.garmin.android.apps.connectmobile"
    private const val WORK="pulse_manual_garmin_briefing"
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_manual_sync",Context.MODE_PRIVATE)
    fun enabled(c:Context)=prefs(c).getBoolean("enabled",true)
    fun setEnabled(c:Context,v:Boolean){prefs(c).edit().putBoolean("enabled",v).apply()}
    fun active(c:Context):Boolean {
        val p=prefs(c)
        return ManualSyncRules.current(p.getString("token",null),p.getString("token","")?:"",p.getLong("requested",0),System.currentTimeMillis())
    }
    fun current(c:Context,token:String,requested:Long)=ManualSyncRules.current(prefs(c).getString("token",null),token,requested,System.currentTimeMillis())
    @Synchronized fun cancel(c:Context) {
        if(prefs(c).contains("token"))Operations.note(c,"manual_sync","Cancelled")
        prefs(c).edit().remove("token").remove("requested").commit()
        WorkManager.getInstance(c).cancelUniqueWork(WORK)
    }
    @Synchronized fun finish(c:Context,token:String,status:String) {
        if(prefs(c).getString("token",null)!=token)return
        Operations.note(c,"manual_sync",status)
        prefs(c).edit().remove("token").remove("requested").commit()
    }
    fun reopen(a:Activity):Boolean=try{val intent=a.packageManager.getLaunchIntentForPackage(PACKAGE);if(intent==null)false else {a.startActivity(intent);true}}catch(_:Exception){false}
    @Synchronized fun start(a:Activity):String {
        if(SharingPause.paused(a))return "Sharing paused. Resume first."
        if(active(a))return "Manual briefing already pending."
        val token=UUID.randomUUID().toString()
        val requested=System.currentTimeMillis()
        val p=prefs(a)
        if(!p.edit().putString("token",token).putLong("requested",requested).commit())return "Could not save manual briefing request."
        val enabled=enabled(a)
        var launched=false
        var note="Garmin sync disabled"
        if(enabled) {
            try {
                val intent=a.packageManager.getLaunchIntentForPackage(PACKAGE)
                if(intent!=null) {
                    a.startActivity(intent)
                    launched=true
                    note="Garmin launch requested; sync not independently confirmed"
                } else note="Garmin Connect unavailable; collecting normally"
            } catch(_:Exception) {note="Garmin launch failed; collecting normally"}
        }
        val wait=ManualSyncRules.delayMs(enabled,launched)
        Operations.note(a,"manual_sync",note)
        Operations.stamp(a,"manual_sync_request",requested)
        Operations.stamp(a,"manual_sync_collect_after",System.currentTimeMillis())
        return try {
            val request=OneTimeWorkRequestBuilder<ManualBriefingWorker>()
                .setInputData(workDataOf("token" to token,"requested" to requested,"delay" to wait,"launch_note" to note))
                .build()
            WorkManager.getInstance(a).enqueueUniqueWork(WORK,ExistingWorkPolicy.REPLACE,request)
            if(launched) "Garmin opened; Pulse checks new health and energy data for up to 2 minutes. Use Back to return and reopen Connect if needed." else "Manual briefing queued; $note."
        }catch(_:Exception){finish(a,token,"Could not enqueue manual report");"Manual briefing could not be queued."}
    }
}
class ManualBriefingWorker(c:Context,params:WorkerParameters):CoroutineWorker(c,params) {
    override suspend fun doWork():Result {
        val c=applicationContext
        val token=inputData.getString("token")?:""
        val requested=inputData.getLong("requested",0L)
        val wait=inputData.getLong("delay",0L)
        val guard={ManualGarminBriefing.current(c,token,requested)}
        if(!guard()) {ManualGarminBriefing.finish(c,token,"Expired or cancelled");return Result.success()}
        Operations.note(c,"manual_sync","Collecting metrics after manual sync window")
        val manual=ManualSyncRules.manualEvidence(wait,requested,System.currentTimeMillis())
        return try {
            val budget=BriefingRules.budget(wait>0,requested,System.currentTimeMillis())
            val summary=MetricPoller.collect(c,manual=manual,windowMs=budget.coerceAtLeast(MetricPollRules.QUERY_TIMEOUT_MS),minimumSyncMs=if(wait>0)(SyncEnergyRules.GARMIN_SETTLE_MS-(System.currentTimeMillis()-requested)).coerceAtLeast(0L) else 0L,guard=guard)
            val note=inputData.getString("launch_note")?:"Not recorded"
            val report=summary.copy(diagnostic=summary.diagnostic+"\nManual Garmin preparation: $note; maximum sync window ${wait/1000}s. Opening Connect does not prove synchronization.")
            MetricHistory.logSummary(c,report,"Manual briefing")
            val ok=guard()&&PulseEmailWorker.sendReport(c,report,kind="Manual",guard=guard)
            ManualGarminBriefing.finish(c,token,if(ok)"Manual briefing sent" else "Manual briefing not sent; see last send status")
            if(ok)Result.success() else Result.failure()
        } catch(e:kotlinx.coroutines.CancellationException){throw e}
          catch(_:Exception){ManualGarminBriefing.finish(c,token,"Manual briefing failed");Result.failure()}
    }
}
