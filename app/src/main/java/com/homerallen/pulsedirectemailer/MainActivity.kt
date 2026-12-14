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

    private val requestHealthPermissions = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        Toast.makeText(this, if (granted.containsAll(HealthSummaryReader.REQUIRED_PERMISSIONS))
            "Health Connect permissions granted." else "Permissions not fully granted.", Toast.LENGTH_SHORT).show()
        refreshStatus()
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
        val cfg = MailPrefs.load(this)
        etSenderEmail.setText(cfg.senderEmail)
        etAppPassword.setText(cfg.appPassword)
        etRecipient.setText(cfg.recipientEmail)
        etSmtpHost.setText(cfg.smtpHost)
        etSmtpPort.setText(cfg.smtpPort.toString())
        cbUseSsl.isChecked = cfg.useSsl
        etDevice.setText(cfg.deviceLabel)
        etIntervalHours.setText(PulseSchedule.timesText(this))
        cbSleepAlerts = findViewById(R.id.cbSleepAlerts)
        etSleepThreshold = findViewById(R.id.etSleepThreshold)
        cbSleepAlerts.isChecked = SleepAlerts.enabled(this)
        etSleepThreshold.setText(SleepAlerts.threshold(this).toString())
        etFallbackBpm.setText(cfg.fallbackBpm.toString())
        findViewById<Button>(R.id.btnExportBackup).setOnClickListener {
            if (backupJsonFromForm() == null) return@setOnClickListener
            // Export visible settings without changing the active schedule or destination.
            exportBackup.launch("Pulse-settings.pulsebackup")
        }
        findViewById<Button>(R.id.btnImportBackup).setOnClickListener {
            importBackup.launch(arrayOf("application/octet-stream","application/*"))
        }
        findViewById<Button>(R.id.btnGrantHealth).setOnClickListener { requestHealthConnectAccess() }
        findViewById<Button>(R.id.btnPhoneActivity).setOnClickListener {
            try { startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            catch (_: Exception) { Toast.makeText(this, "Usage access settings unavailable.", Toast.LENGTH_SHORT).show() }
        }
        findViewById<Button>(R.id.btnSleepClassifier).setOnClickListener {
            if (SleepSignal.allowed(this)) enableSleepClassifier()
            else requestMotionPermission.launch(android.Manifest.permission.ACTIVITY_RECOGNITION)
        }
        findViewById<Button>(R.id.btnDisableSleepClassifier).setOnClickListener {
            SleepSignal.disable(this)
            refreshStatus()
        }
        findViewById<Button>(R.id.btnSaveSchedule).setOnClickListener {
            val times = PulseSchedule.parseTimes(etIntervalHours.text.toString())
            val threshold = etSleepThreshold.text.toString().toIntOrNull()
            if (times == null) { etIntervalHours.error = "Enter 1–24 daily times in HH:mm, separated by commas"; return@setOnClickListener }
            if (threshold == null || threshold !in 80..95) { etSleepThreshold.error = "Enter 80–95"; return@setOnClickListener }
            if (!saveConfig()) return@setOnClickListener
            PulseSchedule.setTimes(this,times)
            PulseSchedule.enable(this)
            SleepAlerts.configure(this,cbSleepAlerts.isChecked,threshold)
            Toast.makeText(this, "Saved daily times and sleep alert settings.", Toast.LENGTH_SHORT).show()
            refreshStatus()
        }
        findViewById<Button>(R.id.btnSendNow).setOnClickListener {
            if (!saveConfig()) return@setOnClickListener
            SleepAlerts.reset(this)
            val button = findViewById<Button>(R.id.btnSendNow)
            button.isEnabled = false
            lifecycleScope.launch {
                try {
                    val summary = HealthSummaryReader.getHourlySummary(this@MainActivity, manualInteraction = true)
                    PulseEmailWorker.sendReport(this@MainActivity, summary)
                    refreshStatus()
                } finally { button.isEnabled = true }
            }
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
        if (::tvStatus.isInitialized) refreshStatus()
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
            val summary = HealthSummaryReader.getHourlySummary(this@MainActivity)
            val pulse = summary.avgBpm?.let { "$it BPM" } ?: "Unavailable"
            val oxygen = summary.avgSpo2?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "N/A"
            tvStatus.text = "Current reading: $pulse, SpO₂ $oxygen, ${summary.likelihood.label()}\n${summary.diagnostic}\n${SleepAlerts.status(this@MainActivity)}\nLast job: ${MailPrefs.getLastStatus(this@MainActivity)}"
        }
    }
}
