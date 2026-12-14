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
    private lateinit var etSmtpHost: EditText
    private lateinit var etSmtpPort: EditText
    private lateinit var cbUseSsl: CheckBox
    private lateinit var etDevice: EditText
    private lateinit var etIntervalHours: EditText
    private lateinit var cbSleepAlerts: CheckBox
    private lateinit var etSleepThreshold: EditText
    private lateinit var etFallbackBpm: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvOperations: TextView
    private var operationsJob: kotlinx.coroutines.Job? = null

    private val requestHealthPermissions = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        Toast.makeText(this, if (granted.containsAll(HealthSummaryReader.REQUIRED_PERMISSIONS))
            "Health Connect permissions granted." else "Permissions not fully granted.", Toast.LENGTH_SHORT).show()
        refreshStatus()
    }
    private val requestBluetoothPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted -> if(granted) showDirectHeart() else Toast.makeText(this,"Bluetooth access declined.",Toast.LENGTH_SHORT).show() }
    private fun showDirectHeart() {
        if(!DirectHeart.allowed(this)) { if(android.os.Build.VERSION.SDK_INT>=31)requestBluetoothPermission.launch(android.Manifest.permission.BLUETOOTH_CONNECT);return }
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
                val port = data.getInt("port")
                require(threshold in 80..95 && port in 1..65535)
                val sender = data.getString("sender")
                val password = data.getString("password")
                val recipient = data.getString("recipient")
                val host = data.getString("host")
                val ssl = data.getBoolean("ssl")
                val device = data.getString("device")
                require(MailPrefs.validConnection(sender,password,recipient,host,port))
                // Stop old deliveries before replacing destination credentials.
                PulseSchedule.disable(this@MainActivity)
                SleepAlerts.configure(this@MainActivity,false,threshold)
                MailPrefs.save(this@MainActivity,sender,password,recipient,host,port,ssl,device,4,0)
                PulseSchedule.setTimes(this@MainActivity,times)
                etSenderEmail.setText(sender); etAppPassword.setText(password); etRecipient.setText(recipient)
                etSmtpHost.setText(host); etSmtpPort.setText(port.toString()); cbUseSsl.isChecked=ssl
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
        etSenderEmail = findViewById(R.id.etSenderEmail)
        etAppPassword = findViewById(R.id.etAppPassword)
        etRecipient = findViewById(R.id.etRecipient)
        etSmtpHost = findViewById(R.id.etSmtpHost)
        etSmtpPort = findViewById(R.id.etSmtpPort)
        cbUseSsl = findViewById(R.id.cbUseSsl)
        etDevice = findViewById(R.id.etDevice)
        etIntervalHours = findViewById(R.id.etIntervalHours)
        etFallbackBpm = findViewById(R.id.etFallbackBpm)
        tvStatus = findViewById(R.id.tvStatus)
        tvOperations = findViewById(R.id.tvOperations)
        findViewById<Button>(R.id.btnRefreshOperations).setOnClickListener { refreshStatus() }
        val syncGarmin=findViewById<CheckBox>(R.id.cbManualGarminSync)
        syncGarmin.isChecked=ManualGarminBriefing.enabled(this)
        syncGarmin.setOnCheckedChangeListener { _,checked -> ManualGarminBriefing.setEnabled(this,checked) }
        val labEmail = findViewById<CheckBox>(R.id.cbLabEmail)
        labEmail.isChecked=MailPrefs.labEmail(this)
        labEmail.setOnCheckedChangeListener { _,enabled -> MailPrefs.setLabEmail(this,enabled) }
        val cfg = MailPrefs.load(this)
        etSenderEmail.setText(cfg.senderEmail)
        etAppPassword.setText(cfg.appPassword)
        // Prevent autofill services from mistaking unrelated settings for identity fields.
        for (view in listOf(etSenderEmail,etRecipient,etSmtpHost,etSmtpPort,etDevice,etIntervalHours,etFallbackBpm)) view.importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        etRecipient.setText(cfg.recipientEmail)
        etSmtpHost.setText(cfg.smtpHost)
        etSmtpPort.setText(cfg.smtpPort.toString())
        cbUseSsl.isChecked = cfg.useSsl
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
        findViewById<Button>(R.id.btnSendNow).setOnClickListener {
            if(ManualGarminBriefing.active(this)) { Toast.makeText(this,"Manual briefing already pending.",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            val port = validFormPort() ?: return@setOnClickListener
            val active = MailPrefs.load(this)
            val changed = active.senderEmail != etSenderEmail.text.toString().trim() || active.recipientEmail != etRecipient.text.toString().trim() || active.appPassword != etAppPassword.text.toString().replace(" ","").trim() || active.smtpHost != etSmtpHost.text.toString().trim() || active.smtpPort != port || active.useSsl != cbUseSsl.isChecked
            if (changed) {
                PulseSchedule.disable(this)
                SleepAlerts.configure(this,false,SleepAlerts.threshold(this))
                Toast.makeText(this,"Email settings changed; save & schedule to resume automatic reports.",Toast.LENGTH_LONG).show()
            }
            if (!saveConfig()) return@setOnClickListener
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
    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) {
            PulseSchedule.recover(this,true)
            SleepAlerts.ensureWork(this)
            refreshStatus()
        }
        operationsJob?.cancel()
        operationsJob=lifecycleScope.launch {
            while(true) { tvOperations.text=Operations.describe(this@MainActivity); kotlinx.coroutines.delay(15_000L) }
        }
    }
    override fun onPause() { operationsJob?.cancel(); operationsJob=null; super.onPause() }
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
        add("Clear seven-day local metric history") { androidx.appcompat.app.AlertDialog.Builder(this).setMessage("Delete locally stored metric readings? New observations will be logged again.").setNegativeButton("Cancel",null).setPositiveButton("Clear"){_,_->MetricHistory.clear(this);refreshStatus()}.show() }
        add("Health Connect: heart rate, oxygen, sleep, steps and background") { requestHealthConnectAccess() }
        add("Phone activity / usage access") {
            try { startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            catch (_: Exception) { Toast.makeText(this,"Usage access settings unavailable.",Toast.LENGTH_SHORT).show() }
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
                    for ((label,key) in listOf("Heart rate" to HealthSummaryReader.HEART,"SpO₂" to HealthSummaryReader.OXYGEN,"Sleep" to HealthSummaryReader.SLEEP,"Steps" to HealthSummaryReader.STEPS,"Background health" to HealthSummaryReader.BACKGROUND))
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
        val port = etSmtpPort.text.toString().trim().toIntOrNull()
        if (port == null || !MailPrefs.validConnection(etSenderEmail.text.toString(),etAppPassword.text.toString(),etRecipient.text.toString(),etSmtpHost.text.toString(),port)) {
            Toast.makeText(this,"Check sender, recipient, app password, SMTP host and port.",Toast.LENGTH_LONG).show()
            return null
        }
        return port
    }
    private fun backupJsonFromForm(): String? {
        val port = validFormPort() ?: return null
        val times = PulseSchedule.parseTimes(etIntervalHours.text.toString()) ?: run { etIntervalHours.error="Enter valid daily times"; return null }
        val threshold = etSleepThreshold.text.toString().toIntOrNull()?.takeIf { it in 80..95 } ?: run { etSleepThreshold.error="Enter 80–95"; return null }
        return org.json.JSONObject().apply {
            put("sender",etSenderEmail.text.toString().trim()); put("password",etAppPassword.text.toString().replace(" ","").trim()); put("recipient",etRecipient.text.toString().trim())
            put("host",etSmtpHost.text.toString().trim()); put("port",port); put("ssl",cbUseSsl.isChecked); put("device",etDevice.text.toString().trim())
            put("times",times.joinToString(", ")); put("threshold",threshold)
        }.toString()
    }
    private fun saveConfig(): Boolean {
        val port = validFormPort() ?: return false
        val hours = 4
        val bpm = etFallbackBpm.text.toString().trim().toIntOrNull() ?: 0
        return try {
            MailPrefs.save(this, etSenderEmail.text.toString(), etAppPassword.text.toString(),
                etRecipient.text.toString(), etSmtpHost.text.toString(), port, cbUseSsl.isChecked,
                etDevice.text.toString(), hours, bpm)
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
                if (HealthSummaryReader.backgroundSupported(client)) requested.add(HealthSummaryReader.BACKGROUND)
                if (granted.containsAll(requested)) {
                    Toast.makeText(this@MainActivity, "Health Connect permissions already granted.", Toast.LENGTH_SHORT).show()
                    refreshStatus()
                } else requestHealthPermissions.launch(requested)
            }
        } else Toast.makeText(this, "Health Connect unavailable.", Toast.LENGTH_LONG).show()
    }
    private fun refreshStatus() {
        lifecycleScope.launch {
            tvOperations.text=Operations.describe(this@MainActivity)
            val summary = HealthSummaryReader.getHourlySummary(this@MainActivity)
            val pulse = summary.avgBpm?.let { "$it BPM" } ?: "Unavailable"
            val oxygen = summary.avgSpo2?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "N/A"
            tvStatus.text = "Current reading: $pulse, SpO₂ $oxygen, ${summary.likelihood.label()}\n${SleepAlerts.status(this@MainActivity)}\n${WakeTracker.label(this@MainActivity,summary)}\nLast job: ${MailPrefs.getLastStatus(this@MainActivity)}\n\nLAB diagnostics:\n${summary.diagnostic}"
        }
    }
}
