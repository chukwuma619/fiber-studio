package com.ebube.fiberstudio

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val rpcExecutor = Executors.newSingleThreadExecutor()
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private lateinit var statusView: TextView
    private lateinit var fundingAddressView: TextView
    private lateinit var keyInput: EditText
    private lateinit var invoiceAmountInput: EditText
    private lateinit var invoiceDescriptionInput: EditText
    private lateinit var logView: TextView
    private lateinit var logScrollView: ScrollView

    private lateinit var prepareButton: Button
    private lateinit var cancelPrepareButton: Button
    private lateinit var startButton: Button
    private lateinit var nodeInfoButton: Button
    private lateinit var readinessButton: Button
    private lateinit var balanceButton: Button
    private lateinit var newInvoiceButton: Button
    private lateinit var listChannelsButton: Button
    private lateinit var stopButton: Button

    private var currentFundingAddress: String? = null

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            appendLog("POST_NOTIFICATIONS permission: $granted")
        }

    private val prepareListener = FiberNative.CkbPrepareListener { status, resultJson ->
        runOnUiThread {
            appendLog("prepare_cb(status=$status): $resultJson")
        }
    }

    private val eventListener = FiberNative.NativeEventListener { eventJson ->
        runOnUiThread {
            appendLog("event: $eventJson")
        }
    }

    private val serviceActionListener = FiberNodeService.ActionListener { action, result ->
        runOnUiThread {
            val detail = if (result.success) result.value ?: "ok" else result.error ?: "failed"
            appendLog("$action -> ${if (result.success) "OK" else "ERROR"}: $detail")
        }
    }

    private val stateListener = FiberRuntime.StateListener { snapshot ->
        runOnUiThread {
            renderState(snapshot)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestNotificationPermissionIfNeeded()

        val padding = resources.getDimensionPixelSize(R.dimen.screen_padding)
        val gap = padding / 2

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safeInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            view.setPadding(
                padding + safeInsets.left,
                padding + safeInsets.top,
                padding + safeInsets.right,
                padding + safeInsets.bottom,
            )
            insets
        }

        val controlsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val headerView = TextView(this).apply {
            text = "${getString(R.string.app_name)} (testnet) · fiber-ffi ${FiberRuntime.version()}"
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
        }
        controlsContainer.addView(headerView)

        statusView = TextView(this).apply {
            textSize = 13f
            setPadding(0, gap / 2, 0, gap / 2)
        }
        controlsContainer.addView(statusView)

        fundingAddressView = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            text = "Funding address: (set key to derive)"
        }
        controlsContainer.addView(fundingAddressView)

        keyInput = EditText(this).apply {
            hint = "Paste 32-byte testnet hex key (optional 0x)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            textSize = 12f
        }
        controlsContainer.addView(keyInput)

        val keyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val saveKeyButton = Button(this).apply {
            text = "Save Key"
            setOnClickListener {
                val raw = keyInput.text?.toString().orEmpty()
                keyInput.text?.clear()
                rpcExecutor.execute {
                    val result = FiberRuntime.saveCkbPrivateKey(this@MainActivity, raw)
                    runOnUiThread {
                        onKeyUpdated("Save key", result)
                    }
                }
            }
        }
        val generateKeyButton = Button(this).apply {
            text = "Generate Key"
            setOnClickListener {
                rpcExecutor.execute {
                    val result = FiberRuntime.generateCkbPrivateKey(this@MainActivity)
                    runOnUiThread {
                        onKeyUpdated("Generate key", result)
                    }
                }
            }
        }
        val copyAddressButton = Button(this).apply {
            text = "Copy Addr"
            setOnClickListener {
                val address = currentFundingAddress
                if (address != null) {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("CKB Funding Address", address))
                    appendLog("Copied funding address to clipboard")
                } else {
                    appendLog("No funding address to copy")
                }
            }
        }
        keyRow.addView(saveKeyButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        keyRow.addView(generateKeyButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        keyRow.addView(copyAddressButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        controlsContainer.addView(keyRow)

        val lifecycleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        prepareButton = Button(this).apply {
            text = "Prepare CKB"
            setOnClickListener {
                appendLog("Calling fiber_prepare_ckb via foreground service...")
                FiberNodeService.prepareCkb(this@MainActivity)
            }
        }
        cancelPrepareButton = Button(this).apply {
            text = "Cancel"
            setOnClickListener {
                appendLog("Calling fiber_cancel_prepare_ckb via foreground service...")
                FiberNodeService.cancelPrepareCkb(this@MainActivity)
            }
        }
        startButton = Button(this).apply {
            text = "Start"
            setOnClickListener {
                appendLog("Calling fiber_start via foreground service...")
                FiberNodeService.startNode(this@MainActivity)
            }
        }
        stopButton = Button(this).apply {
            text = "Stop"
            setOnClickListener {
                appendLog("Calling fiber_stop via foreground service...")
                FiberNodeService.stopNode(this@MainActivity)
            }
        }
        lifecycleRow.addView(prepareButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f))
        lifecycleRow.addView(cancelPrepareButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f))
        lifecycleRow.addView(startButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f))
        lifecycleRow.addView(stopButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f))
        controlsContainer.addView(lifecycleRow)

        val queryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        nodeInfoButton = Button(this).apply {
            text = "Node info"
            setOnClickListener { runRpc("nodeInfo") { FiberRuntime.nodeInfo() } }
        }
        readinessButton = Button(this).apply {
            text = "Readiness"
            setOnClickListener { runRpc("ckbReadiness") { FiberRuntime.ckbReadiness() } }
        }
        balanceButton = Button(this).apply {
            text = "Balance"
            setOnClickListener { runRpc("ckbBalance") { FiberRuntime.ckbBalance() } }
        }
        queryRow.addView(nodeInfoButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        queryRow.addView(readinessButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        queryRow.addView(balanceButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        controlsContainer.addView(queryRow)

        val invoiceInputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        invoiceAmountInput = EditText(this).apply {
            hint = "CKB"
            setText("1")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            textSize = 12f
        }
        invoiceDescriptionInput = EditText(this).apply {
            hint = "Invoice memo"
            setText("debug-test")
            textSize = 12f
        }
        invoiceInputRow.addView(invoiceAmountInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.35f))
        invoiceInputRow.addView(invoiceDescriptionInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.65f))
        controlsContainer.addView(invoiceInputRow)

        val channelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        newInvoiceButton = Button(this).apply {
            text = "New invoice"
            setOnClickListener {
                val amount = invoiceAmountInput.text?.toString().orEmpty()
                val description = invoiceDescriptionInput.text?.toString()
                runRpc("newInvoice") { FiberRuntime.newInvoice(amount, description) }
            }
        }
        listChannelsButton = Button(this).apply {
            text = "List channels"
            setOnClickListener { runRpc("listChannels") { FiberRuntime.listChannels() } }
        }
        val clearLogButton = Button(this).apply {
            text = "Clear"
            setOnClickListener { logView.text = "" }
        }
        channelRow.addView(newInvoiceButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        channelRow.addView(listChannelsButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        channelRow.addView(clearLogButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f))
        controlsContainer.addView(channelRow)

        logView = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(gap, gap, gap, gap)
        }
        logScrollView = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(0x14000000)
            addView(
                logView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        val controlsScroll = ScrollView(this).apply {
            addView(controlsContainer)
        }
        root.addView(controlsScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(logScrollView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        FiberNative.addCkbPrepareListener(prepareListener)
        FiberNative.addNativeEventListener(eventListener)
        FiberNodeService.addActionListener(serviceActionListener)
        FiberRuntime.addStateListener(stateListener)

        refreshFundingAddress()
        appendLog("--- session opened ---")
    }

    override fun onDestroy() {
        FiberNative.removeCkbPrepareListener(prepareListener)
        FiberNative.removeNativeEventListener(eventListener)
        FiberNodeService.removeActionListener(serviceActionListener)
        FiberRuntime.removeStateListener(stateListener)
        rpcExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun refreshFundingAddress() {
        rpcExecutor.execute {
            if (!FiberRuntime.hasCkbKey(this@MainActivity)) {
                runOnUiThread {
                    currentFundingAddress = null
                    fundingAddressView.text = "Funding address: (paste or generate a key)"
                }
                return@execute
            }
            val result = FiberRuntime.deriveFundingAddress(this@MainActivity)
            runOnUiThread {
                if (result.success && result.value != null) {
                    currentFundingAddress = result.value
                    fundingAddressView.text = "Funding address: ${result.value}"
                } else {
                    currentFundingAddress = null
                    fundingAddressView.text = "Funding address error: ${result.error}"
                }
            }
        }
    }

    private fun onKeyUpdated(action: String, result: FiberRuntime.NativeResult) {
        if (result.success && result.value != null) {
            currentFundingAddress = result.value
            fundingAddressView.text = "Funding address: ${result.value}"
            appendLog("$action -> OK; funding address: ${result.value}")
        } else {
            appendLog("$action -> ERROR: ${result.error ?: "unknown error"}")
        }
        renderState(FiberRuntime.currentState())
    }

    private fun runRpc(name: String, call: () -> FiberRuntime.NativeResult) {
        rpcExecutor.execute {
            val result = call()
            runOnUiThread {
                val payload = if (result.success) result.value ?: "" else result.error ?: "unknown error"
                appendLog("$name -> ${if (result.success) "OK" else "ERROR"}\n$payload")
            }
        }
    }

    private fun renderState(snapshot: FiberRuntime.StateSnapshot) {
        val keyState = if (FiberRuntime.hasCkbKey(this)) "set" else "unset"
        val ckbState = if (snapshot.cancelling) "cancelling" else snapshot.prepareStatus
        statusView.text =
            "Key: $keyState | CKB: $ckbState (ready=${snapshot.ckbReady}) | Node running=${snapshot.running}"

        val hasKey = FiberRuntime.hasCkbKey(this)
        prepareButton.isEnabled = hasKey && !snapshot.preparing && !snapshot.cancelling && !snapshot.running
        cancelPrepareButton.isEnabled = snapshot.preparing && !snapshot.cancelling
        startButton.isEnabled = hasKey && !snapshot.running && !snapshot.preparing && !snapshot.cancelling
        nodeInfoButton.isEnabled = snapshot.running
        readinessButton.isEnabled = snapshot.running
        balanceButton.isEnabled = snapshot.running
        newInvoiceButton.isEnabled = snapshot.running
        listChannelsButton.isEnabled = snapshot.running
        stopButton.isEnabled = snapshot.running
    }

    private fun appendLog(message: String) {
        val timestamp = timeFormat.format(Date())
        val line = "[$timestamp] $message\n"
        Log.e("FiberDebug", "[$timestamp] $message")
        runCatching {
            File(filesDir, "debug.log").appendText(line)
        }
        logView.append(line)
        logScrollView.post {
            logScrollView.fullScroll(ScrollView.FOCUS_DOWN)
        }
    }
}
