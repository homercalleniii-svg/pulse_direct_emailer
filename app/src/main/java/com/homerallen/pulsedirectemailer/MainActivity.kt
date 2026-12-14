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
        etIntervalHours.setText("4")
        etIntervalHours.isEnabled = false
        etFallbackBpm.setText(cfg.fallbackBpm.toString())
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
            saveConfig()
            PulseSchedule.enable(this)
            Toast.makeText(this, "Saved: daily at 2:01, 6:01 and 10:01 AM/PM.", Toast.LENGTH_SHORT).show()
            refreshStatus()
        }
        findViewById<Button>(R.id.btnSendNow).setOnClickListener {
            saveConfig()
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
            Toast.makeText(this, "Scheduled emails stopped.", Toast.LENGTH_SHORT).show()
        }
        refreshStatus()
    }
    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) refreshStatus()
    }
    private fun saveConfig() {
        val port = etSmtpPort.text.toString().trim().toIntOrNull() ?: 465
        val hours = 4
        val bpm = etFallbackBpm.text.toString().trim().toIntOrNull() ?: 0
        MailPrefs.save(this, etSenderEmail.text.toString(), etAppPassword.text.toString(),
            etRecipient.text.toString(), etSmtpHost.text.toString(), port, cbUseSsl.isChecked,
            etDevice.text.toString(), hours, bpm)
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
            tvStatus.text = "Current reading: $pulse, SpO₂ $oxygen, ${summary.likelihood.label()}\n${summary.diagnostic}\nLast job: ${MailPrefs.getLastStatus(this@MainActivity)}"
        }
    }
}
