package com.icaruseffect.booxsync

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Date

/**
 * Single programmatic screen (spec M3): per-target connection settings with a
 * test-connection button, global device name, manual sync, auto-sync toggle and
 * a status line. No appcompat / compose / WebView to keep the APK small.
 */
class MainActivity : Activity() {

    private lateinit var config: SyncConfig
    private val statusHandler = Handler(Looper.getMainLooper())

    private lateinit var statusView: TextView
    private lateinit var deviceNameEdit: EditText
    private lateinit var autoSyncButton: Button
    private lateinit var twoWayCheck: CheckBox

    private lateinit var cwaEnabled: CheckBox
    private lateinit var cwaUrl: EditText
    private lateinit var cwaUser: EditText
    private lateinit var cwaPass: EditText
    private lateinit var cwaInsecure: CheckBox

    private lateinit var kosyncEnabled: CheckBox
    private lateinit var kosyncUrl: EditText
    private lateinit var kosyncUser: EditText
    private lateinit var kosyncPass: EditText
    private lateinit var kosyncInsecure: CheckBox
    private lateinit var bookorbitEnabled: CheckBox
    private lateinit var bookorbitUrl: EditText
    private lateinit var bookorbitUser: EditText
    private lateinit var bookorbitPass: EditText
    private lateinit var bookorbitInsecure: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = SyncConfig.get(this)
        requestStoragePermissionIfNeeded()
        setContentView(buildUi())
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onPause() {
        super.onPause()
        saveConfigFromViews()
    }

    // --- permission ---

    private fun requestStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT <= 32) {
            val permission = Manifest.permission.READ_EXTERNAL_STORAGE
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(permission), REQUEST_STORAGE)
            }
        }
    }

    // --- UI construction ---

    private fun buildUi(): View {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(24)
            setPadding(pad, pad, pad, pad)
        }

        root.addView(header("NeoReader Sync"))

        root.addView(header("Device name"))
        deviceNameEdit = editText(config.deviceName)
        root.addView(deviceNameEdit)

        root.addView(divider())
        root.addView(header("Calibre-Web Automated (CWA)"))
        cwaEnabled = checkBox("Enabled", config.targetEnabled(SyncConfig.TARGET_CWA))
        root.addView(cwaEnabled)
        cwaUrl = editText(config.baseUrl(SyncConfig.TARGET_CWA), "https://host/kosync")
        root.addView(cwaUrl)
        cwaUser = editText(config.username(SyncConfig.TARGET_CWA), "username")
        root.addView(cwaUser)
        cwaPass = passwordEdit(config.password(SyncConfig.TARGET_CWA))
        root.addView(cwaPass)
        cwaInsecure = checkBox("Allow insecure TLS", config.insecureTls(SyncConfig.TARGET_CWA))
        root.addView(cwaInsecure)
        root.addView(button("Test connection") { testConnection(SyncConfig.TARGET_CWA) })

        root.addView(divider())
        root.addView(header("KOReader sync server"))
        kosyncEnabled = checkBox("Enabled", config.targetEnabled(SyncConfig.TARGET_KOSYNC))
        root.addView(kosyncEnabled)
        kosyncUrl = editText(config.baseUrl(SyncConfig.TARGET_KOSYNC), "https://host:7200")
        root.addView(kosyncUrl)
        kosyncUser = editText(config.username(SyncConfig.TARGET_KOSYNC), "username")
        root.addView(kosyncUser)
        kosyncPass = passwordEdit(config.password(SyncConfig.TARGET_KOSYNC))
        root.addView(kosyncPass)
        kosyncInsecure = checkBox("Allow insecure TLS", config.insecureTls(SyncConfig.TARGET_KOSYNC))
        root.addView(kosyncInsecure)
        root.addView(button("Test connection") { testConnection(SyncConfig.TARGET_KOSYNC) })
        root.addView(button("Register user") { registerKosync() })

        root.addView(divider())
        root.addView(header("BookOrbit"))
        bookorbitEnabled = checkBox("Enabled", config.targetEnabled(SyncConfig.TARGET_BOOKORBIT))
        root.addView(bookorbitEnabled)
        bookorbitUrl = editText(config.baseUrl(SyncConfig.TARGET_BOOKORBIT), "https://host/api/v1/koreader")
        root.addView(bookorbitUrl)
        bookorbitUser = editText(config.username(SyncConfig.TARGET_BOOKORBIT), "username")
        root.addView(bookorbitUser)
        bookorbitPass = passwordEdit(config.password(SyncConfig.TARGET_BOOKORBIT))
        root.addView(bookorbitPass)
        bookorbitInsecure = checkBox("Allow insecure TLS", config.insecureTls(SyncConfig.TARGET_BOOKORBIT))
        root.addView(bookorbitInsecure)
        root.addView(button("Test connection") { testConnection(SyncConfig.TARGET_BOOKORBIT) })

        root.addView(divider())
        root.addView(button("Sync now") { onSyncNow() })
        autoSyncButton = button(
            if (config.autoSyncEnabled) "Turn auto-sync off" else "Turn auto-sync on"
        ) { onToggleAutoSync() }
        root.addView(autoSyncButton)
        twoWayCheck = checkBox(
            "Two-way sync: pull remote progress into NeoReader",
            config.twoWayEnabled
        )
        root.addView(twoWayCheck)

        statusView = TextView(this).apply {
            setPadding(0, dp(16), 0, 0)
            textSize = 14f
        }
        root.addView(statusView)

        scroll.addView(root)
        return scroll
    }

    // --- actions ---

    private fun onSyncNow() {
        saveConfigFromViews()
        SyncWorker.syncNow(this)
        statusView.text = "Sync queued…"
        statusHandler.postDelayed({ refreshStatus() }, 2500)
        statusHandler.postDelayed({ refreshStatus() }, 6000)
    }

    private fun onToggleAutoSync() {
        val enabled = !config.autoSyncEnabled
        config.autoSyncEnabled = enabled
        if (enabled) SyncWorker.schedulePeriodic(this) else SyncWorker.cancelPeriodic(this)
        refreshStatus()
    }

    private fun testConnection(targetKey: String) {
        saveConfigFromViews()
        val target = buildTarget(targetKey)
        if (target == null) {
            statusView.text = "Test: set a base URL first"
            return
        }
        statusView.text = "Test ${target.name}: connecting…"
        runBackground {
            val result = target.authCheck()
            runOnUiThread { statusView.text = "Test ${target.name}: ${describe(result)}" }
        }
    }

    private fun registerKosync() {
        saveConfigFromViews()
        val url = config.baseUrl(SyncConfig.TARGET_KOSYNC)
        if (url.isBlank()) {
            statusView.text = "Register: set a base URL first"
            return
        }
        val target = KosyncTarget(
            url,
            config.username(SyncConfig.TARGET_KOSYNC),
            config.password(SyncConfig.TARGET_KOSYNC),
            config.insecureTls(SyncConfig.TARGET_KOSYNC)
        )
        statusView.text = "Register: contacting server…"
        runBackground {
            val result = target.register()
            runOnUiThread { statusView.text = "Register: ${describe(result)}" }
        }
    }

    // --- config persistence ---

    private fun saveConfigFromViews() {
        if (!::deviceNameEdit.isInitialized) return
        config.deviceName = deviceNameEdit.text.toString().trim()
        config.setTargetEnabled(SyncConfig.TARGET_CWA, cwaEnabled.isChecked)
        config.setBaseUrl(SyncConfig.TARGET_CWA, cwaUrl.text.toString())
        config.setUsername(SyncConfig.TARGET_CWA, cwaUser.text.toString())
        config.setPassword(SyncConfig.TARGET_CWA, cwaPass.text.toString())
        config.setInsecureTls(SyncConfig.TARGET_CWA, cwaInsecure.isChecked)
        config.setTargetEnabled(SyncConfig.TARGET_KOSYNC, kosyncEnabled.isChecked)
        config.setBaseUrl(SyncConfig.TARGET_KOSYNC, kosyncUrl.text.toString())
        config.setUsername(SyncConfig.TARGET_KOSYNC, kosyncUser.text.toString())
        config.setPassword(SyncConfig.TARGET_KOSYNC, kosyncPass.text.toString())
        config.setInsecureTls(SyncConfig.TARGET_KOSYNC, kosyncInsecure.isChecked)
        config.setTargetEnabled(SyncConfig.TARGET_BOOKORBIT, bookorbitEnabled.isChecked)
        config.setBaseUrl(SyncConfig.TARGET_BOOKORBIT, bookorbitUrl.text.toString())
        config.setUsername(SyncConfig.TARGET_BOOKORBIT, bookorbitUser.text.toString())
        config.setPassword(SyncConfig.TARGET_BOOKORBIT, bookorbitPass.text.toString())
        config.setInsecureTls(SyncConfig.TARGET_BOOKORBIT, bookorbitInsecure.isChecked)
        config.twoWayEnabled = twoWayCheck.isChecked
    }

    private fun buildTarget(key: String): SyncTarget? {
        val url = when (key) {
            SyncConfig.TARGET_CWA -> config.baseUrl(SyncConfig.TARGET_CWA)
            SyncConfig.TARGET_KOSYNC -> config.baseUrl(SyncConfig.TARGET_KOSYNC)
            else -> config.baseUrl(SyncConfig.TARGET_BOOKORBIT)
        }
        if (url.isBlank()) return null
        return when (key) {
            SyncConfig.TARGET_CWA ->
                CwaTarget(url, config.username(key), config.password(key), config.insecureTls(key))
            SyncConfig.TARGET_KOSYNC ->
                KosyncTarget(url, config.username(key), config.password(key), config.insecureTls(key))
            else ->
                BookOrbitTarget(url, config.username(key), config.password(key), config.insecureTls(key))
        }
    }

    private fun describe(result: SyncResult): String = when (result) {
        is SyncResult.Success -> "OK (${result.code})"
        is SyncResult.HttpError -> "HTTP ${result.code}: ${result.body.take(80)}"
        is SyncResult.TransportError -> "Error: ${result.message}"
    }

    private fun refreshStatus() {
        if (!::statusView.isInitialized) return
        if (::autoSyncButton.isInitialized) {
            autoSyncButton.text =
                if (config.autoSyncEnabled) "Turn auto-sync off" else "Turn auto-sync on"
        }
        val ts = config.lastRunTimestamp
        val tsText = if (ts > 0) Date(ts).toString() else "never"
        statusView.text = buildString {
            append("Last run: ").append(tsText).append('\n')
            append("Auto-sync: ").append(if (config.autoSyncEnabled) "on" else "off").append('\n')
            append(config.lastRunSummary.ifEmpty { "No sync yet" })
        }
    }

    private fun runBackground(block: () -> Unit) {
        Thread { block() }.start()
    }

    // --- view helpers ---

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun header(text: String) = TextView(this).apply {
        this.text = text
        textSize = 18f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(16), 0, dp(4))
    }

    private fun editText(initial: String = "", hint: String = "") = EditText(this).apply {
        setText(initial)
        this.hint = hint
        setInputType(InputType.TYPE_CLASS_TEXT)
    }

    private fun passwordEdit(initial: String = "") = EditText(this).apply {
        setText(initial)
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
    }

    private fun checkBox(text: String, checked: Boolean) = CheckBox(this).apply {
        this.text = text
        isChecked = checked
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        setOnClickListener { onClick() }
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(0xFFBBBBBB.toInt())
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)
        ).apply {
            topMargin = dp(16)
            bottomMargin = dp(16)
        }
    }

    companion object {
        private const val REQUEST_STORAGE = 100
    }
}
