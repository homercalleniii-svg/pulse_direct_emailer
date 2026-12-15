package com.homerallen.pulsedirectemailer
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import androidx.work.*
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var etSenderEmail: EditText
    private lateinit var etAppPassword: EditText
    private lateinit var etRecipient: EditText
    private lateinit var etBcc: EditText
    private lateinit var etCc: EditText
    private lateinit var etDevice: EditText
    private lateinit var etIntervalHours: EditText
    private lateinit var cbSleepAlerts: CheckBox
    private lateinit var etSleepThreshold: EditText
    private lateinit var etFallbackBpm: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvOperations: TextView
    private var operationsJob: kotlinx.coroutines.Job? = null
    private var refreshJob: kotlinx.coroutines.Job? = null
    private var displayedWeightDay: String? = null
    private var snapshotSummary: PulseSummary? = null
    private var selectedPanel=R.id.homePanel

    private val requestHealthPermissions = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        Toast.makeText(this, if (granted.containsAll(HealthSummaryReader.REQUIRED_PERMISSIONS))
            "Health Connect permissions granted." else "Permissions not fully granted.", Toast.LENGTH_SHORT).show()
        refreshStatus()
    }
    private val requestBluetoothPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted -> if(granted) showDirectHeart() else Toast.makeText(this,"Bluetooth access declined.",Toast.LENGTH_SHORT).show() }
    private fun showDirectHeart() {
        if(!DirectHeart.allowed(this)) { requestBluetoothPermission.launch(android.Manifest.permission.BLUETOOTH_CONNECT);return }
        val devices=DirectHeart.bonded(this)
        val labels=listOf("Off (Health Connect only)")+devices.map{it.first+" • "+it.second.takeLast(5)}
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Direct heart-rate sensor").setItems(labels.toTypedArray()){_,index->
            DirectHeart.select(this,if(index==0)null else devices[index-1].second)
            Toast.makeText(this,if(index==0)"Direct BLE disabled" else "Selected. Enable heart-rate broadcast on the device.",Toast.LENGTH_LONG).show()
        }.setNegativeButton("Cancel",null).show()
    }
    private val requestMotionPermission = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) enableSleepClassifier()
        else Toast.makeText(this, "Optional motion permission declined.", Toast.LENGTH_SHORT).show()
    }
    private fun enableSleepClassifier() {
        SleepSignal.enable(this) { ok ->
            Toast.makeText(this, if (ok) "Optional Android sleep classifier enabled." else "Sleep classifier unavailable.", Toast.LENGTH_LONG).show()
            refreshStatus()
        }
    }
    private val exportBackup = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> if (uri != null) askBackupPassphrase(true) { pass ->
        val json = backupJsonFromForm()
        if (json == null) { pass.fill(0.toChar()); return@askBackupPassphrase }
        lifecycleScope.launch {
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val bytes = CredentialBackup.encrypt(json,pass)
                    contentResolver.openOutputStream(uri,"wt")?.use { it.write(bytes) } ?: error("Cannot write backup")
                }
                Toast.makeText(this@MainActivity,"Encrypted backup saved.",Toast.LENGTH_LONG).show()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { Toast.makeText(this@MainActivity,"Backup failed; no plaintext was exported.",Toast.LENGTH_LONG).show() }
            finally { pass.fill(0.toChar()) }
        }
    } }
    private val importBackup = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) askBackupPassphrase(false) { pass ->
        lifecycleScope.launch {
            try {
                val data = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val bytes = contentResolver.openInputStream(uri)?.use { stream ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        while (true) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            require(output.size()+count <= CredentialBackup.MAX_BYTES)
                            output.write(buffer,0,count)
                        }
                        output.toByteArray()
                    } ?: error("Cannot read backup")
                    org.json.JSONObject(CredentialBackup.decryptText(bytes,pass))
                }
                val times = PulseSchedule.parseTimes(data.getString("times")) ?: error("Invalid times")
                val threshold = data.getInt("threshold")
                val port = MailPrefs.SMTP_PORT
                require(threshold in 80..95)
                val sender = data.getString("sender")
                val password = data.getString("password")
                val recipient = data.getString("recipient")
                val bcc = requireNotNull(RecipientRules.normalizedBcc(data.optString("bcc","")))
                val cc = requireNotNull(RecipientRules.normalizedCc(data.optString("cc","")))
                val host = MailPrefs.SMTP_HOST
                val ssl = MailPrefs.SMTP_SSL
                val device = data.getString("device")
                require(MailPrefs.validConnection(sender,password,recipient,host,port))
                // Stop old deliveries before replacing destination credentials.
                PulseSchedule.disable(this@MainActivity)
                SleepAlerts.configure(this@MainActivity,false,threshold)
                MailPrefs.save(this@MainActivity,sender,password,recipient,host,port,ssl,device,4,0,bcc,cc)
                PulseSchedule.setTimes(this@MainActivity,times)
                etSenderEmail.setText(sender); etAppPassword.setText(password); etRecipient.setText(recipient); etBcc.setText(bcc); etCc.setText(cc)
                etDevice.setText(device); etIntervalHours.setText(PulseSchedule.timesText(this@MainActivity))
                etSleepThreshold.setText(threshold.toString()); cbSleepAlerts.isChecked=false
                Toast.makeText(this@MainActivity,"Settings restored. Review and enable your schedule.",Toast.LENGTH_LONG).show()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { Toast.makeText(this@MainActivity,"Restore failed: incorrect passphrase or invalid backup.",Toast.LENGTH_LONG).show() }
            finally { pass.fill(0.toChar()) }
        }
    } }
    private fun askBackupPassphrase(export: Boolean, proceed: (CharArray)->Unit) {
        val panel = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(32,12,32,12) }
        val first = EditText(this).apply { hint="Backup passphrase"; inputType=129; isSaveEnabled=false }
        val second = EditText(this).apply { hint="Confirm passphrase"; inputType=129; isSaveEnabled=false }
        panel.addView(first); if (export) panel.addView(second)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(if (export) "Protect encrypted backup" else "Unlock encrypted backup")
            .setMessage(if (export) "Use at least 12 characters. Keep this passphrase separately; it cannot be recovered." else "Enter the passphrase used to encrypt this file.")
            .setView(panel).setNegativeButton("Cancel",null).setPositiveButton(if (export) "Encrypt" else "Restore",null).create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (first.text.length < 12) { first.error="At least 12 characters"; return@setOnClickListener }
                if (export && first.text.toString()!=second.text.toString()) { second.error="Passphrases differ"; return@setOnClickListener }
                val pass = first.text.toString().toCharArray()
                first.text.clear(); second.text.clear(); dialog.dismiss(); proceed(pass)
            }
        }
        dialog.setOnDismissListener { first.text.clear(); second.text.clear() }
        dialog.show()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.pulseRoot)){v,insets->
            val bars=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);insets
        }
        setupDailyDashboard(savedInstanceState==null)
        etSenderEmail = findViewById(R.id.etSenderEmail)
        etAppPassword = findViewById(R.id.etAppPassword)
        etRecipient = findViewById(R.id.etRecipient)
        etBcc = findViewById(R.id.etBcc)
        etCc = findViewById(R.id.etCc)
        etDevice = findViewById(R.id.etDevice)
        etIntervalHours = findViewById(R.id.etIntervalHours)
        etFallbackBpm = findViewById(R.id.etFallbackBpm)
        tvStatus = findViewById(R.id.tvStatus)
        tvOperations = findViewById(R.id.tvOperations)
        findViewById<Button>(R.id.btnRefreshOperations).setOnClickListener { refreshStatus() }
        findViewById<Button>(R.id.btnDataManagement).setOnClickListener{showDataManagement()}
        findViewById<Button>(R.id.btnSaveOnly).setOnClickListener{saveSettingsOnly()}
        val syncGarmin=findViewById<CheckBox>(R.id.cbManualGarminSync)
        syncGarmin.isChecked=ManualGarminBriefing.enabled(this)
        syncGarmin.setOnCheckedChangeListener { _,checked -> ManualGarminBriefing.setEnabled(this,checked) }
        val cfg = MailPrefs.load(this)
        etSenderEmail.setText(cfg.senderEmail)
        etAppPassword.setText(cfg.appPassword)
        // Prevent autofill services from mistaking unrelated settings for identity fields.
        for (view in listOf(etSenderEmail,etRecipient,etCc,etBcc,etDevice,etIntervalHours,etFallbackBpm)) view.importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        etRecipient.setText(cfg.recipientEmail)
        etBcc.setText(cfg.bccEmail)
        etCc.setText(cfg.ccEmail)
        etDevice.setText(cfg.deviceLabel)
        etIntervalHours.setText(PulseSchedule.timesText(this))
        etIntervalHours.setOnClickListener { showScheduleEditor() }
        findViewById<Button>(R.id.btnEditTimes).setOnClickListener { showScheduleEditor() }
        findViewById<Button>(R.id.btnPermissions).setOnClickListener { showPermissions() }
        cbSleepAlerts = findViewById(R.id.cbSleepAlerts)
        etSleepThreshold = findViewById(R.id.etSleepThreshold)
        cbSleepAlerts.isChecked = SleepAlerts.enabled(this)
        etSleepThreshold.setText(SleepAlerts.threshold(this).toString())
        etFallbackBpm.setText("0")
        etSleepThreshold.importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        findViewById<Button>(R.id.btnExportBackup).setOnClickListener {
            if (backupJsonFromForm() == null) return@setOnClickListener
            // Export visible settings without changing the active schedule or destination.
            exportBackup.launch("Pulse-settings.pulsebackup")
        }
        findViewById<Button>(R.id.btnImportBackup).setOnClickListener {
            importBackup.launch(arrayOf("application/octet-stream","application/*"))
        }
        findViewById<Button>(R.id.btnSaveSchedule).setOnClickListener {
            val times = PulseSchedule.parseTimes(etIntervalHours.text.toString())
            val threshold = etSleepThreshold.text.toString().toIntOrNull()
            if (times == null) { etIntervalHours.error = "Enter 1–24 daily times in HH:mm, separated by commas"; return@setOnClickListener }
            if (threshold == null || threshold !in 80..95) { etSleepThreshold.error = "Enter 80–95"; return@setOnClickListener }
            // Stop old scheduled work before switching credentials or times.
            if (validFormPort() == null) return@setOnClickListener
            PulseSchedule.disable(this)
            SleepAlerts.configure(this,false,SleepAlerts.threshold(this))
            if (!saveConfig()) { refreshStatus(); return@setOnClickListener }
            PulseSchedule.setTimes(this,times)
            PulseSchedule.enable(this)
            SleepAlerts.configure(this,cbSleepAlerts.isChecked,threshold)
            Toast.makeText(this, "Saved daily times and sleep alert settings.", Toast.LENGTH_SHORT).show()
            refreshStatus()
        }
        findViewById<Button>(R.id.btnReopenGarmin).setOnClickListener { if(!ManualGarminBriefing.reopen(this))Toast.makeText(this,"Garmin Connect unavailable.",Toast.LENGTH_SHORT).show() }
        findViewById<Button>(R.id.btnSendNow).setOnClickListener {
            if(SharingPause.paused(this)){Toast.makeText(this,"Sharing paused. Resume first.",Toast.LENGTH_LONG).show();return@setOnClickListener}
            if(ManualGarminBriefing.active(this)) { Toast.makeText(this,"Manual briefing already pending.",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            val port = validFormPort() ?: return@setOnClickListener
            val active = MailPrefs.load(this)
            val changed = active.senderEmail != etSenderEmail.text.toString().trim() || active.recipientEmail != RecipientRules.normalizedTo(etRecipient.text.toString()) || active.ccEmail != RecipientRules.normalizedCc(etCc.text.toString()) || active.bccEmail != RecipientRules.normalizedBcc(etBcc.text.toString()) || active.appPassword != etAppPassword.text.toString().replace(" ","").trim()
            val resumeSchedule=changed&&PulseSchedule.enabled(this)
            val resumeAlerts=changed&&SleepAlerts.enabled(this)
            val priorThreshold=SleepAlerts.threshold(this)
            if(changed){
                PulseSchedule.disable(this)
                SleepAlerts.configure(this,false,priorThreshold)
            }
            if (!saveConfig()) {if(resumeSchedule)PulseSchedule.enable(this);if(resumeAlerts)SleepAlerts.configure(this,true,priorThreshold);refreshStatus();return@setOnClickListener}
            if(resumeSchedule)PulseSchedule.enable(this)
            if(resumeAlerts)SleepAlerts.configure(this,true,priorThreshold)
            SleepAlerts.reset(this)
            val status=ManualGarminBriefing.start(this)
            Toast.makeText(this,status,Toast.LENGTH_LONG).show()
            refreshStatus()
        }
        findViewById<Button>(R.id.btnStopSchedule).setOnClickListener {
            PulseSchedule.disable(this)
            SleepAlerts.configure(this,false,SleepAlerts.threshold(this))
            cbSleepAlerts.isChecked = false
            Toast.makeText(this, "Scheduled emails and sleep alerts stopped.", Toast.LENGTH_SHORT).show()
            refreshStatus()
        }
        refreshStatus()
    }
    private fun setupDailyDashboard(prompt:Boolean) {
        val field=findViewById<EditText>(R.id.etDailyWeight)
        field.importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        syncWeightDay()
        findViewById<Button>(R.id.btnEditStatus).setOnClickListener{showStatusEditor()}
        findViewById<Button>(R.id.btnShareSnapshot).setOnClickListener{showSnapshotPicker()}
        findViewById<Button>(R.id.btnShareFromTab).setOnClickListener{showSnapshotPicker()}
        findViewById<Button>(R.id.btnPreviewReport).setOnClickListener{showReportPreview()}
        findViewById<Button>(R.id.btnDemo).setOnClickListener{showLabScenarios()}
        findViewById<Button>(R.id.btnConnect).setOnClickListener{showPermissions()}
        findViewById<Button>(R.id.btnTrendWeights).setOnClickListener{showWeights()}
        findViewById<Button>(R.id.btnTrendHistory).setOnClickListener{showSensorHistory()}
        findViewById<Button>(R.id.btnProductMetrics).setOnClickListener{showProductMetrics()}
        findViewById<Button>(R.id.btnDeliverySettings).setOnClickListener{findViewById<Button>(R.id.btnSettingsTab).performClick();findViewById<android.view.View>(R.id.settingsPanel).visibility=android.view.View.VISIBLE}
        findViewById<Button>(R.id.btnLab).setOnClickListener{showLab()}
        findViewById<Button>(R.id.btnEditNotes).setOnClickListener{showAddNote()}
        findViewById<Button>(R.id.btnViewJournal).setOnClickListener{showJournal()}
        findViewById<Button>(R.id.btnArchiveJournal).setOnClickListener{androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Stop sharing all notes?").setMessage("Notes stay in your local journal but are omitted from future reports.").setNegativeButton("Cancel",null).setPositiveButton("Archive"){_,_->if(JournalStore.archiveAll(this)){refreshDaily();refreshStatus()}else Toast.makeText(this,"Journal could not be updated",Toast.LENGTH_SHORT).show()}.show()}
        setupNavigation()
        findViewById<Button>(R.id.btnTracking).setOnClickListener{TrackingScreen(this){refreshDaily()}.menu()}
        findViewById<Button>(R.id.btnTrackingJournal).setOnClickListener{TrackingScreen(this){refreshDaily()}.menu()}
        findViewById<Button>(R.id.btnQuickEnergy).setOnClickListener{TrackingScreen(this){refreshDaily()}.energy()}
        findViewById<Button>(R.id.btnPauseSharing).setOnClickListener{toggleSharingPause()}
        findViewById<Button>(R.id.btnPauseFromSharing).setOnClickListener{toggleSharingPause()}
        findViewById<Button>(R.id.btnClearStatus).setOnClickListener{if(DailyLog.applyStatus(this,"")){refreshDaily();refreshStatus()}else Toast.makeText(this,"Could not clear status",Toast.LENGTH_SHORT).show()}
        findViewById<Button>(R.id.btnClearWeight).setOnClickListener{if(DailyLog.clearWeight(this)){field.text.clear();refreshDaily();refreshStatus()}else Toast.makeText(this,"Could not clear weight",Toast.LENGTH_SHORT).show()}
        findViewById<Button>(R.id.btnSaveWeight).setOnClickListener {
            if(syncWeightDay()){field.error="New day: enter today’s measured weight";return@setOnClickListener}
            val value=DailyRules.weight(field.text.toString())
            if(value==null){field.error="Enter weight in pounds (40–1000)";return@setOnClickListener}
            if(DailyLog.saveWeight(this,value)){Toast.makeText(this,"Today's weight saved",Toast.LENGTH_SHORT).show();refreshDaily();refreshStatus()}else field.error="Could not save"
        }
        findViewById<Button>(R.id.btnWeightHistory).setOnClickListener {showWeights()}
        findViewById<Button>(R.id.btnCheckIn).setOnClickListener{showCheckIn()}
        fun toggle(button:Int,panel:Int,title:String){
            val b=findViewById<Button>(button);val v=findViewById<android.view.View>(panel)
            b.setOnClickListener{val open=v.visibility!=android.view.View.VISIBLE;v.visibility=if(open)android.view.View.VISIBLE else android.view.View.GONE;b.text=title+(if(open)" −" else " +")}
        }
        toggle(R.id.btnSettingsToggle,R.id.settingsPanel,"Email & schedule settings")
        toggle(R.id.btnDiagnosticsToggle,R.id.diagnosticsPanel,"Diagnostics")
        refreshDaily()
        // Value first; check-in remains available on demand.
    }
    private fun toggleSharingPause(){
        val paused=SharingPause.paused(this)
        val title=if(paused)"Resume email sharing?" else "Pause all Pulse email sharing?"
        val detail=if(paused)"Future scheduled reports can go to your saved To, CC and BCC recipients. Review those addresses and included journal notes first. No catch-up reports will be sent from the paused period." else "Stops future automated and manual Pulse email attempts, including LAB emails. Tracking continues. An email already accepted or in flight cannot be recalled."
        confirm(title,detail){if(SharingPause.set(this,!paused)){refreshDaily();refreshStatus()}else Toast.makeText(this,"Could not change sharing state",Toast.LENGTH_LONG).show()}
    }
    private fun showProductMetrics(){
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Local product diagnostics")
            .setMessage(LocalProductMetrics.summary(this)+"\n\nOptional counts only: qualified dashboard days and share chooser launches. No health values, recipients or identity are recorded or uploaded. Turning off erases the counters.")
            .setNegativeButton("Close",null).setPositiveButton(if(LocalProductMetrics.enabled(this))"Turn off and erase" else "Enable"){_,_->LocalProductMetrics.setEnabled(this,!LocalProductMetrics.enabled(this))}.show()
    }
    private fun showReportPreview(){
        val now=java.time.Instant.now();val zone=java.time.ZoneId.systemDefault()
        val summary=snapshotSummary?:PulseSummary(null,0,"unknown","none","none","unavailable","")
        val report=EmailHud.render(summary,BuildInfo.VERSION,"Preview",now,zone,"",dailyWeight=DailyLog.weight(this,now.toEpochMilli(),zone),manualFields=DailyLog.manualFields(this))
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Report preview · no email sent")
            .setMessage(if(report.hasContent)"Subject: "+report.subject+"\n\n"+report.body else "No reportable fields. A report would be skipped.")
            .setPositiveButton("Close",null).show()
    }
    private fun refreshTrends(){
        lifecycleScope.launch{
            val now=System.currentTimeMillis();val zone=java.time.ZoneId.systemDefault()
            val data=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                ProductRules.weightTrend(DailyLog.weights(this@MainActivity),DailyRules.day(now,zone)) to ProductRules.dailyPulse(MetricHistory.history(this@MainActivity,now),now,zone)
            }
            val weights=data.first
            findViewById<TextView>(R.id.tvWeightTrend).text=if(weights.isEmpty())"No dated weights yet" else weights.joinToString("\n"){it.day+"  ·  "+String.format(java.util.Locale.US,"%.1f lbs",it.pounds)}+(if(weights.size>=2)"\nChange across recorded dates: "+String.format(java.util.Locale.US,"%+.1f lbs",weights.last().pounds-weights.first().pounds) else "")
            findViewById<TextView>(R.id.tvPulseTrend).text=if(data.second.isEmpty())"No local pulse history yet" else data.second.joinToString("\n"){it.first+"  ·  "+String.format(java.util.Locale.US,"%.0f bpm",it.second)}
        }
    }
    private fun showLab(){
        val options=arrayOf("Run offline self-checks","Synthetic scenario / email preview","Preview synthetic share card","Live SMTP To / CC / BCC test","Live device acceptance checklist")
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Pulse Lab").setItems(options){_,i->
            when(i){
                0->{val now=java.time.Instant.now();val results=LabRules.run(now,java.time.ZoneId.systemDefault());androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Offline checks: ${results.count{it.passed}}/${results.size}").setMessage(results.joinToString("\n"){(if(it.passed)"PASS " else "FAIL ")+it.name}).setPositiveButton("Done",null).show()}
                1->showLabScenarios()
                2->{val now=java.time.Instant.now();val zone=java.time.ZoneId.systemDefault();val r=LabRules.report(LabScenario.RESTED,now,zone);showSnapshotPreview(SnapshotRules.create(r,SnapshotField.entries.toSet(),now,zone).copy(synthetic=true))}
                3->showLabSmtp()
                4->androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Device acceptance — manual").setMessage("1. Review Health Connect and Bluetooth permissions.\n2. Open Garmin Connect and confirm fresh readings.\n3. Create, edit and delete a test journal entry and dated weight.\n4. Review and share a synthetic card.\n5. Send a LAB email and check each inbox.\n6. Confirm alarm timing, restart and background behavior.\n7. Test encrypted settings export/restore on a spare device.\n8. Review font scaling, dark mode and screen reader.\nUse a spare device or Android test profile for real storage changes. No checks are marked passed automatically.").setPositiveButton("Close",null).show()
            }
        }.setNegativeButton("Close",null).show()
    }
    private fun showLabScenarios(){
        val scenarios=LabScenario.entries
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Synthetic data — no writes or sends").setItems(scenarios.map{it.title}.toTypedArray()){_,i->
            val now=java.time.Instant.now();val r=LabRules.report(scenarios[i],now,java.time.ZoneId.systemDefault())
            androidx.appcompat.app.AlertDialog.Builder(this).setTitle("LAB · "+scenarios[i].title).setMessage(if(r.hasContent)"Subject: "+r.subject+"\n\n"+r.body else "No reportable fields. Email would be skipped.").setPositiveButton("Done",null).show()
        }.setNegativeButton("Close",null).show()
    }
    private var labSending=false
    private fun showLabSmtp(){
        if(SharingPause.paused(this)){Toast.makeText(this,"Sharing paused. Resume first.",Toast.LENGTH_LONG).show();return}
        val privacyGeneration=SharingPause.generation(this)
        if(labSending){Toast.makeText(this,"LAB email already in progress",Toast.LENGTH_SHORT).show();return}
        val cfg=MailPrefs.load(this)
        val plan=RecipientRules.plan(cfg.recipientEmail,cfg.ccEmail,cfg.bccEmail)
        if(plan==null||!MailPrefs.validConnection(cfg.senderEmail,cfg.appPassword,cfg.recipientEmail,cfg.smtpHost,cfg.smtpPort)){Toast.makeText(this,"Save valid email settings first",Toast.LENGTH_LONG).show();return}
        val names="To: "+plan.to.joinToString(", "){it.address}+"\nCC: "+plan.cc.joinToString(", "){it.address}+"\nBCC: "+plan.bcc.joinToString(", "){it.address}
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Send real LAB test email?").setMessage(names+"\n\n"+LabRules.SMTP_BODY).setNegativeButton("Cancel",null).setPositiveButton("Send test"){_,_->
            if(!labSending){labSending=true;lifecycleScope.launch{
                try{
                    val result=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){check(SharingPause.allowed(this@MainActivity,privacyGeneration)){"Sharing paused"};SmtpMailer.sendEmail(cfg.senderEmail,cfg.appPassword,cfg.recipientEmail,LabRules.SMTP_SUBJECT,LabRules.SMTP_BODY,cfg.bccEmail,cfg.ccEmail)}
                    androidx.appcompat.app.AlertDialog.Builder(this@MainActivity).setTitle("LAB delivery result").setMessage(result.label()+"\nServer acceptance is not inbox delivery.").setPositiveButton("Done",null).show()
                }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){androidx.appcompat.app.AlertDialog.Builder(this@MainActivity).setTitle("LAB delivery failed").setMessage(e.javaClass.simpleName).setPositiveButton("Done",null).show()}finally{labSending=false}
            }}
        }.show()
    }
    private fun showSnapshotPicker(){
        val now=java.time.Instant.now();val zone=java.time.ZoneId.systemDefault()
        val summary=snapshotSummary?:PulseSummary(null,0,"unknown","none","none","unavailable","")
        val report=EmailHud.render(summary,BuildInfo.VERSION,"Share",now,zone,"",dailyWeight=DailyLog.weight(this,now.toEpochMilli(),zone),manualFields=DailyLog.manualFields(this).copy(journal=emptyList()))
        val items=SnapshotRules.available(report)
        val selected=BooleanArray(items.size)
        val builder=androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Choose what to share").setMessage("No personal metrics are selected by default. Journal entries and email addresses are never included. Review before sharing.")
        if(items.isNotEmpty())builder.setMultiChoiceItems(items.map{it.value}.toTypedArray(),selected){_,i,checked->selected[i]=checked}
        builder.setNegativeButton("Cancel",null).setPositiveButton("Preview"){_,_->
            val fields=items.filterIndexed{i,_->selected[i]}.map{it.field}.toSet()
            val snapshot=SnapshotRules.create(report,fields,now,zone)
            showSnapshotPreview(snapshot)
        }.show()
    }
    private fun showSnapshotPreview(snapshot:ShareSnapshot){
        val image=ImageView(this).apply{adjustViewBounds=true;maxHeight=(resources.displayMetrics.heightPixels*0.5).toInt();setImageBitmap(SnapshotShare.bitmap(snapshot));contentDescription=snapshot.text()}
        val panel=ScrollView(this).apply{addView(image)}
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Review your snapshot").setView(panel).setNegativeButton("Cancel",null).setNeutralButton("Share text"){_,_->
            startActivity(android.content.Intent.createChooser(SnapshotShare.textIntent(snapshot),"Share Pulse snapshot"));if(!snapshot.synthetic)LocalProductMetrics.share(this)
        }.setPositiveButton("Share image"){_,_->
            lifecycleScope.launch{
                try{
                    val intent=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){SnapshotShare.imageIntent(this@MainActivity,snapshot)}
                    startActivity(android.content.Intent.createChooser(intent,"Share Pulse snapshot"));if(!snapshot.synthetic)LocalProductMetrics.share(this@MainActivity)
                }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){Toast.makeText(this@MainActivity,"Could not create share image",Toast.LENGTH_SHORT).show()}
            }
        }.show()
    }
    private fun syncWeightDay():Boolean {
        val today=DailyRules.day(System.currentTimeMillis(),java.time.ZoneId.systemDefault())
        if(displayedWeightDay==today)return false
        val changed=displayedWeightDay!=null
        displayedWeightDay=today
        findViewById<EditText>(R.id.etDailyWeight).setText(DailyLog.weight(this)?.pounds?.toString().orEmpty())
        return changed
    }
    private fun setupNavigation(){
        val tabs=listOf(R.id.btnHomeTab to R.id.homePanel,R.id.btnTrendsTab to R.id.trendsPanel,R.id.btnJournalTab to R.id.journalPanel,R.id.btnSharingTab to R.id.sharingPanel,R.id.btnSettingsTab to R.id.configPanel)
        fun select(panel:Int){
            selectedPanel=panel
            tabs.forEach{(button,view)->
                findViewById<android.view.View>(view).visibility=if(view==panel)android.view.View.VISIBLE else android.view.View.GONE
                findViewById<Button>(button).isEnabled=view!=panel
            }
        }
        tabs.forEach{(button,view)->findViewById<Button>(button).setOnClickListener{select(view);refreshDaily();if(view==R.id.trendsPanel)refreshTrends();if(view==R.id.homePanel)refreshStatus();findViewById<ScrollView>(R.id.pulseScroll).scrollTo(0,0)}}
        select(R.id.homePanel)
    }
    private fun showStatusEditor(){
        val input=EditText(this).apply{
            hint="e.g. Swimming, working out, resting"
            setSingleLine(true);filters=arrayOf(android.text.InputFilter.LengthFilter(ManualStatusRules.MAX_LENGTH))
            importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO;isSaveEnabled=false
            setText(DailyLog.status(this@MainActivity).orEmpty());selectAll()
        }
        val container=LinearLayout(this).apply{setPadding(24,8,24,8);addView(input,LinearLayout.LayoutParams(-1,-2))}
        val dialog=androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Current status").setMessage("Optional. Apply saves text and its timestamp. Blank clears it. Applied status is shared with report recipients.").setView(container).setNegativeButton("Cancel",null).setPositiveButton("Apply",null).create()
        dialog.setOnShowListener{dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val raw=input.text.toString()
            if(ManualStatusRules.normalize(raw)==null){input.error="Use a single line of plain text";return@setOnClickListener}
            if(DailyLog.applyStatus(this,raw)){dialog.dismiss();refreshDaily();refreshStatus()}else input.error="Could not save"
        }}
        dialog.show()
    }
    private fun showAddNote(){
        val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,8,24,8)}
        val input=EditText(this).apply{
            hint="Write a journal entry";setSingleLine(true)
            filters=arrayOf(android.text.InputFilter.LengthFilter(TimestampedTextRules.MAX_NOTES))
            importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO;isSaveEnabled=false
        }
        val share=CheckBox(this).apply{text="Include in future pulse emails";isChecked=false}
        panel.addView(input);panel.addView(share)
        val dialog=androidx.appcompat.app.AlertDialog.Builder(this).setTitle("New journal entry").setMessage("A separate timestamp is saved for every entry. Shared entries go to all configured recipients.").setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Add",null).create()
        dialog.setOnShowListener{dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val raw=input.text.toString()
            if(TimestampedTextRules.normalizeNotes(raw).isNullOrEmpty()){input.error="Enter a nonblank, single-line note";return@setOnClickListener}
            if(JournalStore.add(this,raw,share.isChecked)){dialog.dismiss();refreshDaily();refreshStatus()}
            else input.error="Could not add entry. Journal limit: ${JournalRules.MAX_ENTRIES}; delete an entry if full."
        }}
        dialog.show()
    }
    private fun showJournal(){
        val items=JournalStore.entries(this)
        if(items==null){Toast.makeText(this,"Journal data unavailable; stored data preserved.",Toast.LENGTH_LONG).show();return}
        if(items.isEmpty()){Toast.makeText(this,"No journal entries yet",Toast.LENGTH_SHORT).show();return}
        val ordered=items.asReversed()
        val wall=System.currentTimeMillis();val zone=java.time.ZoneId.systemDefault()
        val labels=ordered.map{e->e.text+"\n"+(TimestampedTextRules.timestamp(e.timestamped(),wall,zone)?:"Timestamp unavailable")+" · "+(if(e.included)"In reports" else "Local only")}
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Journal · ${items.size} entries").setItems(labels.toTypedArray()){_,i->showJournalEntry(ordered[i])}.setNegativeButton("Close",null).show()
    }
    private fun showJournalEntry(e:JournalEntry){
        val action=if(e.included)"Keep local only" else "Include in reports"
        val options=arrayOf("Edit text",action,"Delete entry")
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle(e.text).setItems(options){_,i->
            when(i){
                0->showEditNote(e)
                1->changed(JournalStore.include(this,e.id,!e.included))
                2->confirm("Delete this entry?","Previously delivered emails are unaffected."){changed(JournalStore.delete(this,e.id))}
            }
        }.setNegativeButton("Close",null).show()
    }
    private fun showEditNote(e:JournalEntry){
        val input=EditText(this).apply{setSingleLine(true);filters=arrayOf(android.text.InputFilter.LengthFilter(TimestampedTextRules.MAX_NOTES));isSaveEnabled=false;setText(e.text);selectAll()}
        val d=androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Edit journal entry").setMessage("Original timestamp is preserved; the edit receives its own timestamp.").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        d.setOnShowListener{d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            if(JournalStore.update(this,e.id,input.text.toString())){d.dismiss();changed(true)}else input.error="Invalid note or save failed"
        }};d.show()
    }
    private fun confirm(title:String,message:String,action:()->Unit){
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->action()}.show()
    }
    private fun changed(ok:Boolean){
        Toast.makeText(this,if(ok)"Saved" else "Change could not be saved",Toast.LENGTH_SHORT).show()
        if(ok){snapshotSummary=null;SnapshotShare.clear(this);displayedWeightDay=null;refreshDaily();refreshStatus()}
    }
    private fun showWeights(){
        val entries=DailyLog.weights(this)
        val labels=listOf("+ Add a dated weight")+entries.map{it.day+" · "+it.pounds+" lbs"}
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Weight history").setItems(labels.toTypedArray()){_,i->if(i==0)editWeight(null)else editWeight(entries[i-1])}.setNegativeButton("Close",null).show()
    }
    private fun editWeight(existing:DailyWeight?){
        val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,8,24,8)}
        val date=EditText(this).apply{hint="YYYY-MM-DD";setSingleLine(true);isSaveEnabled=false;setText(existing?.day?:DailyRules.day(System.currentTimeMillis(),java.time.ZoneId.systemDefault()));isEnabled=existing==null}
        val value=EditText(this).apply{hint="Weight (lbs)";inputType=8194;isSaveEnabled=false;setText(existing?.pounds?.toString().orEmpty())}
        panel.addView(date);panel.addView(value)
        val builder=androidx.appcompat.app.AlertDialog.Builder(this).setTitle(if(existing==null)"Add dated weight" else "Edit weight").setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Save",null)
        if(existing!=null)builder.setNeutralButton("Delete"){_,_->confirm("Delete weight?",existing.day+" · "+existing.pounds+" lbs"){changed(DailyLog.deleteWeightForDay(this,existing.day))}}
        val d=builder.create();d.setOnShowListener{d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val day=date.text.toString().trim();val pounds=DailyRules.weight(value.text.toString())
            if(!DataManagementRules.validWeightDay(day,DailyRules.day(System.currentTimeMillis(),java.time.ZoneId.systemDefault()))){date.error="Enter a valid date no later than today";return@setOnClickListener}
            if(pounds==null){value.error="Enter 40–1000 lbs";return@setOnClickListener}
            val save={if(DailyLog.saveWeightForDay(this,day,pounds)){d.dismiss();changed(true)}else value.error="Save failed"}
            if(existing==null&&DailyLog.weights(this).any{it.day==day})confirm("Replace recorded weight?",day,save)else save()
        }};d.show()
    }
    private fun showSavedCheckIn(){
        val c=DailyLog.checkIn(this)
        if(c==null){showCheckIn();return}
        val stamp=TimestampedTextRules.timestamp(TimestampedText("",c.time),System.currentTimeMillis(),java.time.ZoneId.systemDefault())?:"Timestamp unavailable"
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Saved energy check-in").setMessage("$stamp\nEnergy: ${c.energy}/10\nRestoration: ${c.restored}/10\nSleepiness: ${c.sleepiness}/10\nStrain: ${c.strain}/10\nAwake: ${c.awakeHours} h").setPositiveButton("Correct answers"){_,_->showCheckIn(c)}.setNeutralButton("Delete"){_,_->confirm("Delete check-in?","The self-reported estimate will no longer use these answers."){changed(DailyLog.deleteCheckIn(this))}}.setNegativeButton("Close",null).show()
    }
    private fun showDataManagement(){
        val labels=arrayOf("Weight history","Journal entries","Current status","Saved energy check-in","Read / delete sensor history","Read / delete observation log","Clear local sensor and observation history","Delete email credentials and recipients","Delete all manually entered health data","Privacy and permissions","Erase all app data (Android settings)")
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Manage your data").setItems(labels){_,i->
            when(i){
                0->showWeights();1->showJournal();2->showStatusEditor();3->showSavedCheckIn();4->showSensorHistory();5->showObservationHistory()
                6->confirm("Clear local telemetry?","Provider records are unaffected. New readings can be collected again."){runCatching{MetricHistory.clear(this)}.onSuccess{Toast.makeText(this,"Local telemetry cleared",Toast.LENGTH_SHORT).show()}.onFailure{Toast.makeText(this,"Clear failed",Toast.LENGTH_SHORT).show()}}
                7->confirm("Remove email configuration?","Stops scheduled reports and clears stored credentials and recipients."){PulseSchedule.disable(this);SleepAlerts.configure(this,false,85);if(MailPrefs.clearConfig(this)){etSenderEmail.text.clear();etAppPassword.text.clear();etRecipient.text.clear();etCc.text.clear();etBcc.text.clear();cbSleepAlerts.isChecked=false;Toast.makeText(this,"Email configuration deleted",Toast.LENGTH_SHORT).show()}else Toast.makeText(this,"Delete failed",Toast.LENGTH_SHORT).show()}
                8->confirm("Erase manually entered health data?","All local weights, status, journal, check-in answers and new tracking logs will be removed. Email sharing will return to paused."){SharingPause.set(this,true);changed(DailyLog.clear(this))}
                9->showPermissions()
                10->startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+packageName)))
            }
        }.setNegativeButton("Close",null).show()
    }
    private fun showSensorHistory(){
        val rows=MetricHistory.history(this,System.currentTimeMillis()).asReversed()
        if(rows.isEmpty()){Toast.makeText(this,"No local sensor readings",Toast.LENGTH_SHORT).show();return}
        fun page(offset:Int){
            val batch=rows.drop(offset).take(100)
            val labels=batch.map{p->p.metric+" · "+p.value+" · "+java.time.Instant.ofEpochMilli(p.time).atZone(java.time.ZoneId.systemDefault()).toString()+"\n"+p.source}
            val b=androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Sensor history · ${offset+1}–${offset+batch.size} of ${rows.size}").setItems(labels.toTypedArray()){_,i->
                val item=batch[i];confirm("Delete local reading?",labels[i]+"\nSource data may be imported again."){Toast.makeText(this,if(runCatching{MetricHistory.deletePoint(this,item)}.getOrDefault(false))"Deleted" else "Delete failed",Toast.LENGTH_SHORT).show()}
            }.setNegativeButton("Close",null)
            if(offset+batch.size<rows.size)b.setPositiveButton("Next"){_,_->page(offset+batch.size)}
            if(offset>0)b.setNeutralButton("Previous"){_,_->page((offset-100).coerceAtLeast(0))}
            b.show()
        };page(0)
    }
    private fun showObservationHistory(){
        val rows=runCatching{MetricHistory.observations(this)}.getOrElse{Toast.makeText(this,"Observation log unavailable",Toast.LENGTH_SHORT).show();return}
        if(rows.isEmpty()){Toast.makeText(this,"No observations",Toast.LENGTH_SHORT).show();return}
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Recent observations · up to 200").setItems(rows.map{it.kind+" · "+java.time.Instant.ofEpochMilli(it.time).toString()}.toTypedArray()){_,i->
            val r=rows[i]
            androidx.appcompat.app.AlertDialog.Builder(this).setTitle(r.kind).setMessage(runCatching{org.json.JSONObject(r.payload).toString(2)}.getOrDefault(r.payload)).setNegativeButton("Close",null).setNeutralButton("Delete"){_,_->confirm("Delete observation?","This removes the local derived record."){Toast.makeText(this,if(runCatching{MetricHistory.deleteObservation(this,r.id)}.getOrDefault(false))"Deleted" else "Delete failed",Toast.LENGTH_SHORT).show()}}.show()
        }.setNegativeButton("Close",null).show()
    }
    private fun saveSettingsOnly(){
        val times=PulseSchedule.parseTimes(etIntervalHours.text.toString())?:run{etIntervalHours.error="Enter valid times";return}
        val threshold=etSleepThreshold.text.toString().toIntOrNull()?.takeIf{it in 80..95}?:run{etSleepThreshold.error="Enter 80–95";return}
        if(validFormPort()==null)return
        val scheduled=PulseSchedule.enabled(this)
        val priorAlerts=SleepAlerts.enabled(this);val priorThreshold=SleepAlerts.threshold(this)
        PulseSchedule.disable(this);SleepAlerts.configure(this,false,threshold)
        if(!saveConfig()){if(scheduled)PulseSchedule.enable(this);if(priorAlerts)SleepAlerts.configure(this,true,priorThreshold);return}
        PulseSchedule.setTimes(this,times)
        if(scheduled)PulseSchedule.enable(this)
        SleepAlerts.configure(this,cbSleepAlerts.isChecked,threshold)
        Toast.makeText(this,"Settings saved",Toast.LENGTH_SHORT).show()
        refreshStatus()
    }
    private fun refreshDaily(){
        val paused=SharingPause.paused(this)
        val label=if(paused)"Sharing paused · Resume" else "Sharing enabled · Pause"
        findViewById<Button>(R.id.btnPauseSharing).text=label
        findViewById<Button>(R.id.btnPauseFromSharing).text=label
        findViewById<TextView>(R.id.tvHydrationSummary).text=TrackingScreen(this){}.waterSummary()
        syncWeightDay()
        val fields=DailyLog.manualFields(this)
        val wall=System.currentTimeMillis()
        val zone=java.time.ZoneId.systemDefault()
        fun display(entry:TimestampedText?,textId:Int,timeId:Int,clearId:Int){
            findViewById<TextView>(textId).text=entry?.text?:"Not set"
            val time=findViewById<TextView>(timeId)
            val stamp=TimestampedTextRules.timestamp(entry,wall,zone)
            time.text=stamp?.let{"Applied: $it"}.orEmpty()
            time.visibility=if(stamp==null)android.view.View.GONE else android.view.View.VISIBLE
            findViewById<Button>(clearId).isEnabled=entry!=null
        }
        display(fields.status,R.id.tvCurrentStatus,R.id.tvStatusTimestamp,R.id.btnClearStatus)
        val journal=JournalStore.entries(this)
        val count=journal?.count{it.included}?:0
        findViewById<TextView>(R.id.tvJournalCount).text=if(journal==null)"Journal unavailable" else "${journal.size} entries · $count in reports"
        findViewById<TextView>(R.id.tvCurrentNotes).text=if(journal==null)"Stored entries could not be read." else journal.asReversed().take(4).joinToString("\n\n"){e->e.text+"\n"+(TimestampedTextRules.timestamp(e.timestamped(),wall,zone)?:"Timestamp unavailable")+" · "+(if(e.included)"In reports" else "Local only")}.ifEmpty{"No entries yet. Add a note to start your timeline."}
        findViewById<Button>(R.id.btnArchiveJournal).isEnabled=count>0
        findViewById<Button>(R.id.btnViewJournal).isEnabled=!journal.isNullOrEmpty()
        val c=DailyLog.checkIn(this)
        val w=DailyLog.weight(this)
        findViewById<TextView>(R.id.tvDailyStatus).text=(w?.let{"Today: "+it.pounds+" lbs"}?:"Weight not logged today")+"  •  "+(if(DailyRules.fresh(c,System.currentTimeMillis()))"Check-in saved" else "Check-in due")
    }
    private fun showCheckIn(existing:EnergyCheckIn?=null){
        val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,8,24,8)}
        val labels=listOf("1. Current physical and mental energy (0 depleted – 10 full)","2. How restorative was your last sleep? (0 poor – 10 excellent)","3. How sleepy are you right now? (0 alert – 10 struggling to stay awake)","4. How demanding has your day been? (0 rest – 10 extreme strain)","5. How many hours have you been awake since your main sleep? (0–24)")
        val inputs=labels.mapIndexed{i,label->
            panel.addView(TextView(this).apply{text=label;textSize=15f;setPadding(0,12,0,0)})
            EditText(this).apply{hint=if(i==4)"0–24 hours" else "0–10";inputType=android.text.InputType.TYPE_CLASS_NUMBER;importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO;isSaveEnabled=false;existing?.let{setText(listOf(it.energy,it.restored,it.sleepiness,it.strain,it.awakeHours)[i].toString())};panel.addView(this)}
        }
        val dialog=androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Energy check-in").setMessage("Five quick questions. Optional; answers stay on this device.").setView(ScrollView(this).apply{addView(panel)}).setNegativeButton("Skip",null).setPositiveButton("Save",null).create()
        dialog.setOnShowListener{dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val values=inputs.mapIndexed{i,e->e.text.toString().toIntOrNull()?.takeIf{it in 0..(if(i==4)24 else 10)}.also{if(it==null)e.error="Enter a valid number"}}
            if(values.any{it==null})return@setOnClickListener
            val v=values.filterNotNull()
            if(DailyLog.saveCheckIn(this,EnergyCheckIn(existing?.time?:System.currentTimeMillis(),v[0],v[1],v[2],v[3],v[4]))){dialog.dismiss();refreshDaily();refreshStatus()}else Toast.makeText(this,"Could not save check-in",Toast.LENGTH_SHORT).show()
        }}
        dialog.show()
    }
    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) {
            refreshDaily()
            PulseSchedule.recover(this,true)
            SleepAlerts.ensureWork(this)
            refreshStatus()
        }
        operationsJob?.cancel()
        operationsJob=lifecycleScope.launch {
            while(true) { refreshDaily(); tvOperations.text=Operations.describe(this@MainActivity); kotlinx.coroutines.delay(15_000L) }
        }
    }
    override fun onPause() { operationsJob?.cancel(); operationsJob=null; refreshJob?.cancel();super.onPause() }
    private fun showScheduleEditor() {
        val original = PulseSchedule.parseTimes(etIntervalHours.text.toString()) ?: PulseSchedule.parseTimes(PulseSchedule.DEFAULT_TIMES)!!
        val draft = original.toMutableList()
        val panel = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(24,8,24,8) }
        val list = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list); layoutParams=LinearLayout.LayoutParams(-1,0,1f) }
        panel.addView(scroll)
        lateinit var redraw: ()->Unit
        fun choose(existing: java.time.LocalTime?) {
            val initial = existing ?: java.time.LocalTime.now().withSecond(0).withNano(0)
            android.app.TimePickerDialog(this,{ _,hour,minute ->
                val chosen = java.time.LocalTime.of(hour,minute)
                if (chosen in draft && chosen != existing) {
                    Toast.makeText(this,"This time is already in the list.",Toast.LENGTH_SHORT).show()
                } else if (existing != null || draft.size < 24) {
                    if (existing != null) draft.remove(existing)
                    if (chosen !in draft) draft.add(chosen)
                    redraw()
                }
            },initial.hour,initial.minute,true).show()
        }
        redraw = {
            list.removeAllViews()
            for (time in draft.sorted()) {
                val line = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
                val edit = Button(this).apply { text=time.toString(); layoutParams=LinearLayout.LayoutParams(0,-2,1f); setOnClickListener { choose(time) } }
                val remove = Button(this).apply { text="−"; contentDescription="Remove $time"; setOnClickListener { draft.remove(time); redraw() } }
                line.addView(edit); line.addView(remove); list.addView(line)
            }
        }
        panel.addView(Button(this).apply { text="+ Add time"; setOnClickListener {
            if (draft.size >= 24) Toast.makeText(this@MainActivity,"Maximum 24 times.",Toast.LENGTH_SHORT).show() else choose(null)
        } })
        panel.addView(Button(this).apply { text="Restore six default times"; setOnClickListener {
            draft.clear(); draft.addAll(PulseSchedule.parseTimes(PulseSchedule.DEFAULT_TIMES)!!); redraw()
        } })
        redraw()
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Daily transmission times (24-hour)")
            .setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Apply",null).create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (draft.isEmpty()) { Toast.makeText(this,"Add at least one time.",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                etIntervalHours.setText(draft.sorted().joinToString(", "))
                dialog.dismiss()
            }
        }
        dialog.show()
        // Give the scrollable list a bounded height without relying on dialog measurement weights.
        scroll.layoutParams=LinearLayout.LayoutParams(-1,(220*resources.displayMetrics.density).toInt())
    }
    private fun showPermissions() {
        val panel = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(24,8,24,8) }
        val status = TextView(this).apply { text="Checking permissions…" }
        panel.addView(status)
        fun add(label: String, action: ()->Unit) {
            panel.addView(Button(this).apply { text=label; setOnClickListener { action() } })
        }
        add("Direct Bluetooth heart-rate sensor") { showDirectHeart() }
        add("Clear private weight and check-in log") { androidx.appcompat.app.AlertDialog.Builder(this).setMessage("Delete all locally entered weights, current status, journal entries and check-in answers?").setNegativeButton("Cancel",null).setPositiveButton("Clear"){_,_->SharingPause.set(this,true);DailyLog.clear(this);findViewById<EditText>(R.id.etDailyWeight).text.clear();refreshDaily();refreshStatus()}.show() }
        add("Clear seven-day local metric history") { androidx.appcompat.app.AlertDialog.Builder(this).setMessage("Delete locally stored metric readings? New observations will be logged again.").setNegativeButton("Cancel",null).setPositiveButton("Clear"){_,_->MetricHistory.clear(this);refreshStatus()}.show() }
        add("Health Connect: heart rate, sleep, steps, HRV, resting HR, optional oxygen and background") { requestHealthConnectAccess() }
        add("Phone activity / usage access") {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Optional phone activity access")
                .setMessage("Pulse reads screen, unlock and coarse app-activity event timestamps to improve awake/asleep estimates, including before background email reports. It does not retain app names, typed text or message contents. Only the resulting wellness estimate can appear in reports to your chosen recipients. You can decline or revoke this access in Android Settings; other data sources will still work.")
                .setNegativeButton("Not now",null)
                .setPositiveButton("Open Android settings"){_,_->
                    try { startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    catch (_: Exception) { Toast.makeText(this,"Usage access settings unavailable.",Toast.LENGTH_SHORT).show() }
                }.show()
        }
        add("Enable Android sleep classifier / motion") {
            if (SleepSignal.allowed(this)) enableSleepClassifier() else requestMotionPermission.launch(android.Manifest.permission.ACTIVITY_RECOGNITION)
        }
        add("Disable Android sleep classifier") { SleepSignal.disable(this); SleepAlerts.reset(this); refreshStatus() }
        if(android.os.Build.VERSION.SDK_INT>=31) add("Allow exact scheduled alarms") {
            try { startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:$packageName"))) }
            catch(_:Exception) { Toast.makeText(this,"Exact alarm settings unavailable.",Toast.LENGTH_SHORT).show() }
        }
        add("Android app settings / battery") {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName")))
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Permissions & device settings")
            .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("Done",null).create()
        dialog.show()
        lifecycleScope.launch {
            val lines = mutableListOf<String>()
            try {
                if (HealthConnectClient.getSdkStatus(this@MainActivity)==HealthConnectClient.SDK_AVAILABLE) {
                    val client = HealthConnectClient.getOrCreate(this@MainActivity)
                    val granted = client.permissionController.getGrantedPermissions()
                    for ((label,key) in listOf("Heart rate" to HealthSummaryReader.HEART,"SpO₂" to HealthSummaryReader.OXYGEN,"Sleep" to HealthSummaryReader.SLEEP,"Steps" to HealthSummaryReader.STEPS,"HRV" to RecoveryReader.HRV,"Resting heart rate" to RecoveryReader.RESTING,"Background health" to HealthSummaryReader.BACKGROUND))
                        lines.add("$label: ${if(key in granted) "Granted" else "Not granted"}")
                } else lines.add("Health Connect unavailable")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { lines.add("Health permission status unavailable") }
            lines.add("Usage access: ${if(PhoneActivity.allowed(this@MainActivity)) "Granted" else "Not granted"}")
            lines.add("Motion permission: ${if(SleepSignal.allowed(this@MainActivity)) "Granted" else "Not granted"}")
            lines.add(SleepSignal.read(this@MainActivity).note)
            lines.add("No typing content, microphone, location or app names collected by Pulse.")
            lines.add("Reopen this panel to refresh permissions after changing them.")
            status.text=lines.joinToString("\n")
        }
    }
    private fun validFormPort(): Int? {
        val port = MailPrefs.SMTP_PORT
        if(RecipientRules.parseTo(etRecipient.text.toString())==null){etRecipient.error="Enter 1–10 valid addresses";return null}
        if(RecipientRules.parseCc(etCc.text.toString())==null){etCc.error="Enter up to 10 valid addresses";return null}
        if (!MailPrefs.validConnection(etSenderEmail.text.toString(),etAppPassword.text.toString(),etRecipient.text.toString(),MailPrefs.SMTP_HOST,port)) {
            Toast.makeText(this,"Check Gmail sender, recipient and 16-character app password.",Toast.LENGTH_LONG).show()
            return null
        }
        if(RecipientRules.parseBcc(etBcc.text.toString())==null){etBcc.error="Enter up to 10 addresses separated by commas or semicolons";return null}
        return port
    }
    private fun backupJsonFromForm(): String? {
        val port = validFormPort() ?: return null
        val times = PulseSchedule.parseTimes(etIntervalHours.text.toString()) ?: run { etIntervalHours.error="Enter valid daily times"; return null }
        val threshold = etSleepThreshold.text.toString().toIntOrNull()?.takeIf { it in 80..95 } ?: run { etSleepThreshold.error="Enter 80–95"; return null }
        return org.json.JSONObject().apply {
            put("sender",etSenderEmail.text.toString().trim()); put("password",etAppPassword.text.toString().replace(" ","").trim()); put("recipient",RecipientRules.normalizedTo(etRecipient.text.toString())); put("cc",RecipientRules.normalizedCc(etCc.text.toString())); put("bcc",RecipientRules.normalizedBcc(etBcc.text.toString()))
            put("host",MailPrefs.SMTP_HOST); put("port",port); put("ssl",MailPrefs.SMTP_SSL); put("device",etDevice.text.toString().trim())
            put("times",times.joinToString(", ")); put("threshold",threshold)
        }.toString()
    }
    private fun saveConfig(): Boolean {
        val port = validFormPort() ?: return false
        val hours = 4
        val bpm = etFallbackBpm.text.toString().trim().toIntOrNull() ?: 0
        return try {
            MailPrefs.save(this, etSenderEmail.text.toString(), etAppPassword.text.toString(),
                etRecipient.text.toString(), MailPrefs.SMTP_HOST, port, MailPrefs.SMTP_SSL,
                etDevice.text.toString(), hours, bpm, etBcc.text.toString(), etCc.text.toString())
            true
        } catch (_: Exception) {
            Toast.makeText(this,"Secure credential storage unavailable; settings not saved.",Toast.LENGTH_LONG).show()
            false
        }
    }
    private fun requestHealthConnectAccess() {
        if (HealthConnectClient.getSdkStatus(this) == HealthConnectClient.SDK_AVAILABLE) {
            lifecycleScope.launch {
                val client = HealthConnectClient.getOrCreate(this@MainActivity)
                val granted = client.permissionController.getGrantedPermissions()
                val requested = HealthSummaryReader.REQUIRED_PERMISSIONS.toMutableSet()
                requested.add(HealthSummaryReader.STEPS)
                requested.add(HealthSummaryReader.OXYGEN)
                requested.add(RecoveryReader.HRV)
                requested.add(RecoveryReader.RESTING)
                if (HealthSummaryReader.backgroundSupported(client)) requested.add(HealthSummaryReader.BACKGROUND)
                if (granted.containsAll(requested)) {
                    Toast.makeText(this@MainActivity, "Health Connect permissions already granted.", Toast.LENGTH_SHORT).show()
                    refreshStatus()
                } else requestHealthPermissions.launch(requested)
            }
        } else Toast.makeText(this, "Health Connect unavailable.", Toast.LENGTH_LONG).show()
    }
    private fun refreshStatus() {
        refreshJob?.cancel()
        refreshJob=lifecycleScope.launch {
            tvOperations.text=Operations.describe(this@MainActivity)
            val summary = HealthSummaryReader.getHourlySummary(this@MainActivity)
            val recovery=try{kotlinx.coroutines.withTimeoutOrNull(6500L){RecoveryReader.collect(this@MainActivity)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){null}
            val now=java.time.Instant.now()
            val enriched=summary.copy(recovery=DailyRules.blend(recovery,DailyLog.checkIn(this@MainActivity),now.toEpochMilli()))
            snapshotSummary=enriched
            val card=EmailHud.render(enriched,BuildInfo.VERSION,"Dashboard",now,java.time.ZoneId.systemDefault(),"",dailyWeight=DailyLog.weight(this@MainActivity),manualFields=DailyLog.manualFields(this@MainActivity).copy(journal=emptyList()))
            val model=ProductRules.today(card)
            findViewById<TextView>(R.id.tvPulseTile).text=model.pulse?:"Unavailable"
            findViewById<TextView>(R.id.tvAwakeTile).text=model.awake?:"Unknown"
            findViewById<TextView>(R.id.tvWeightTile).text=model.weight?:"Not logged"
            findViewById<TextView>(R.id.tvEnergyTile).text=model.energy?:"Unavailable"
            val confidence=EmailHud.energyConfidence(enriched.recovery)
            findViewById<TextView>(R.id.tvDashboard).text=if(model.hasValue)"Energy: $confidence input confidence · estimates are not medical assessments" else "Start with a check-in, weight, or connected data. No account needed."
            val progress=findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.energyProgress)
            val score=model.energy?.substringBefore("/")?.toIntOrNull()
            progress.visibility=if(score==null)android.view.View.GONE else android.view.View.VISIBLE
            if(score!=null)progress.setProgressCompat(score,true)
            findViewById<TextView>(R.id.tvDataSource).text=if(summary.dataOrigins.isEmpty())"Connected source: not established" else "Reported data sources: "+summary.dataOrigins.sorted().joinToString(", ")
            if(model.hasValue&&selectedPanel==R.id.homePanel)LocalProductMetrics.value(this@MainActivity)
            val pulse = summary.avgBpm?.let { "$it BPM" } ?: "Unavailable"
            val oxygen = summary.avgSpo2?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "N/A"
            tvStatus.text = "Current reading: $pulse, SpO₂ $oxygen, ${summary.likelihood.label()}\n${SleepAlerts.status(this@MainActivity)}\n${WakeTracker.label(this@MainActivity,summary)}\nLast job: ${MailPrefs.getLastStatus(this@MainActivity)}\n\nLAB diagnostics:\n${summary.diagnostic}"
        }
    }
}
