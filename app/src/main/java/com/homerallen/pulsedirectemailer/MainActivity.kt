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
        etIntervalHours.setText(cfg.intervalHours.toString())
        etFallbackBpm.setText(cfg.fallbackBpm.toString())
        findViewById<Button>(R.id.btnGrantHealth).setOnClickListener { requestHealthConnectAccess() }
        findViewById<Button>(R.id.btnSaveSchedule).setOnClickListener {
            saveConfig()
            val updated = MailPrefs.load(this)
            PulseEmailWorker.scheduleInterval(this, updated.intervalHours)
            Toast.makeText(this, "Saved and scheduled every ${updated.intervalHours}h.", Toast.LENGTH_SHORT).show()
            refreshStatus()
        }
        findViewById<Button>(R.id.btnSendNow).setOnClickListener {
            saveConfig()
            val req = OneTimeWorkRequestBuilder<PulseEmailWorker>()
                .setInputData(Data.Builder().putBoolean(PulseEmailWorker.KEY_FORCE_SEND, true).build())
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(this).enqueue(req)
            Toast.makeText(this, "Sending pulse email directly via SMTP...", Toast.LENGTH_SHORT).show()
            WorkManager.getInstance(this).getWorkInfoByIdLiveData(req.id).observe(this) { info ->
                if (info?.state?.isFinished == true) refreshStatus()
            }
        }
        findViewById<Button>(R.id.btnStopSchedule).setOnClickListener {
            WorkManager.getInstance(this).cancelUniqueWork(PulseEmailWorker.WORK_NAME)
            Toast.makeText(this, "Scheduled emails stopped.", Toast.LENGTH_SHORT).show()
        }
        refreshStatus()
    }
    private fun saveConfig() {
        val port = etSmtpPort.text.toString().trim().toIntOrNull() ?: 465
        val hours = (etIntervalHours.text.toString().trim().toIntOrNull() ?: 1).coerceIn(1,24)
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
                if (granted.containsAll(HealthSummaryReader.REQUIRED_PERMISSIONS)) {
                    Toast.makeText(this@MainActivity, "Health Connect permissions already granted.", Toast.LENGTH_SHORT).show()
                    refreshStatus()
                } else requestHealthPermissions.launch(HealthSummaryReader.REQUIRED_PERMISSIONS)
            }
        } else Toast.makeText(this, "Health Connect unavailable.", Toast.LENGTH_LONG).show()
    }
    private fun refreshStatus() {
        lifecycleScope.launch {
            val summary = HealthSummaryReader.getHourlySummary(this@MainActivity)
            val summaryText = summary?.let { "${it.avgBpm} BPM | ${it.readingType} | state=${it.sleepState} | ${it.source}" } ?: "None"
            tvStatus.text = "Current Reading: $summaryText\nLast Job: ${MailPrefs.getLastStatus(this@MainActivity)}"
        }
    }
}
