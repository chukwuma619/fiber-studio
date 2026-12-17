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
import android.view.View
import android.widget.Button
import android.widget.CheckBox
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
import org.json.JSONObject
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
    private lateinit var includeClosedCheckBox: CheckBox
    private lateinit var copyInvoiceButton: Button
    private lateinit var stopButton: Button

    private lateinit var jitLspPubkeyInput: EditText
    private lateinit var jitMaxAmountInput: EditText
    private lateinit var jitMaxOpenFeeInput: EditText
    private lateinit var disableSyncGraphCheckBox: CheckBox
    private lateinit var disableBuiltInWatchtowerCheckBox: CheckBox
    private lateinit var watchtowerUrlInput: EditText
    private lateinit var watchtowerTokenInput: EditText
    private lateinit var livenessUrlInput: EditText
    private lateinit var lagToleranceInput: EditText
    private lateinit var historyStartBlockInput: EditText

    private lateinit var peerMultiaddrInput: EditText
    private lateinit var savePeerCheckBox: CheckBox
    private lateinit var connectPeerButton: Button
    private lateinit var listPeersButton: Button

    private lateinit var payInvoiceInput: EditText
    private lateinit var trampolineHopsInput: EditText
    private lateinit var payAmountInput: EditText
    private lateinit var payMaxFeeInput: EditText
    private lateinit var payDryRunCheckBox: CheckBox
    private lateinit var sendPaymentButton: Button
    private lateinit var listPaymentsButton: Button
    private lateinit var hopsInfoInput: EditText
    private lateinit var routerJsonInput: EditText
    private lateinit var paymentHashInput: EditText
    private lateinit var buildRouterButton: Button
    private lateinit var sendWithRouterButton: Button
    private lateinit var getPaymentButton: Button

    private var currentFundingAddress: String? = null
    private var lastInvoice: String? = null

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

        val invoiceActionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        newInvoiceButton = Button(this).apply {
            text = "New Invoice"
            setOnClickListener {
                val amount = invoiceAmountInput.text?.toString().orEmpty()
                val description = invoiceDescriptionInput.text?.toString()
                runRpc(
                    "newInvoice",
                    onSuccess = { payload ->
                        val invoice = payload.trim()
                        if (invoice.isNotEmpty()) {
                            lastInvoice = invoice
                        }
                    },
                ) { FiberRuntime.newInvoice(amount, description) }
            }
        }
        copyInvoiceButton = Button(this).apply {
            text = "Copy Invoice"
            setOnClickListener {
                val invoice = lastInvoice
                if (invoice != null) {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Fiber Invoice", invoice))
                    appendLog("Copied latest invoice to clipboard")
                } else {
                    appendLog("No invoice generated yet")
                }
            }
        }
        val clearLogButton = Button(this).apply {
            text = "Clear Log"
            setOnClickListener { logView.text = "" }
        }
        invoiceActionRow.addView(newInvoiceButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        invoiceActionRow.addView(copyInvoiceButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        invoiceActionRow.addView(clearLogButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f))
        controlsContainer.addView(invoiceActionRow)

        val channelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        listChannelsButton = Button(this).apply {
            text = "List Channels"
            setOnClickListener {
                val includeClosed = includeClosedCheckBox.isChecked
                runRpc("listChannels") { FiberRuntime.listChannels(includeClosed) }
            }
        }
        includeClosedCheckBox = CheckBox(this).apply {
            text = "Closed"
            textSize = 11f
        }
        channelRow.addView(listChannelsButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        channelRow.addView(includeClosedCheckBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        controlsContainer.addView(channelRow)

        val configPanel = buildConfigPanel()
        val peersPanel = buildPeersPanel()
        val payPanel = buildPayPanel()

        val panelToggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        panelToggleRow.addView(
            buildPanelToggleButton("Config", configPanel),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        panelToggleRow.addView(
            buildPanelToggleButton("Peers", peersPanel),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        panelToggleRow.addView(
            buildPanelToggleButton("Pay", payPanel),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        controlsContainer.addView(panelToggleRow)
        controlsContainer.addView(configPanel)
        controlsContainer.addView(peersPanel)
        controlsContainer.addView(payPanel)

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
        root.addView(controlsScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.05f))
        root.addView(logScrollView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.95f))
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

    private fun runRpc(
        name: String,
        onSuccess: ((String) -> Unit)? = null,
        call: () -> FiberRuntime.NativeResult,
    ) {
        rpcExecutor.execute {
            val result = call()
            runOnUiThread {
                val payload = if (result.success) result.value ?: "" else result.error ?: "unknown error"
                appendLog("$name -> ${if (result.success) "OK" else "ERROR"}\n$payload")
                if (result.success && onSuccess != null) {
                    onSuccess(payload)
                }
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
        connectPeerButton.isEnabled = snapshot.running
        listPeersButton.isEnabled = snapshot.running
        sendPaymentButton.isEnabled = snapshot.running
        listPaymentsButton.isEnabled = snapshot.running
        buildRouterButton.isEnabled = snapshot.running
        sendWithRouterButton.isEnabled = snapshot.running
        getPaymentButton.isEnabled = snapshot.running
        stopButton.isEnabled = snapshot.running
    }

    private fun buildPanelToggleButton(label: String, panel: LinearLayout): Button =
        Button(this).apply {
            text = "$label ▸"
            setOnClickListener {
                val expanding = panel.visibility != View.VISIBLE
                panel.visibility = if (expanding) View.VISIBLE else View.GONE
                text = if (expanding) "$label ▾" else "$label ▸"
            }
        }

    private fun smallInput(hintText: String, password: Boolean = false): EditText =
        EditText(this).apply {
            hint = hintText
            textSize = 11f
            if (password) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        }

    private fun buildConfigPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 8, 0, 8)
        }

        jitLspPubkeyInput = smallInput("jit_lsp_pubkey (66 hex chars)")
        jitMaxAmountInput = smallInput("jit_max_amount (shannons)")
        jitMaxOpenFeeInput = smallInput("jit_max_open_fee (shannons)")
        disableSyncGraphCheckBox = CheckBox(this).apply {
            text = "sync_network_graph = false"
            textSize = 11f
        }
        disableBuiltInWatchtowerCheckBox = CheckBox(this).apply {
            text = "disable_built_in_watchtower = true"
            textSize = 11f
        }
        watchtowerUrlInput = smallInput("standalone_watchtower_rpc_url (https://...)")
        watchtowerTokenInput = smallInput("standalone_watchtower_token (Bearer)", password = true)
        livenessUrlInput = smallInput("peer_funding_liveness_rpc_url (https://...)")
        lagToleranceInput = smallInput("operational_lag_tolerance (blocks, e.g. 20)")
        historyStartBlockInput = smallInput("history_start_block override (0x..., optional)")

        panel.addView(jitLspPubkeyInput)
        val jitNumsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        jitNumsRow.addView(jitMaxAmountInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        jitNumsRow.addView(jitMaxOpenFeeInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(jitNumsRow)

        val checkRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        checkRow.addView(disableSyncGraphCheckBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        checkRow.addView(disableBuiltInWatchtowerCheckBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(checkRow)

        panel.addView(watchtowerUrlInput)
        panel.addView(watchtowerTokenInput)
        panel.addView(livenessUrlInput)

        val ckbRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        ckbRow.addView(lagToleranceInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        ckbRow.addView(historyStartBlockInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(ckbRow)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val studioPresetButton = Button(this).apply {
            text = "Studio Preset"
            setOnClickListener {
                val updated = RuntimeConfigStore.studioLspTestnetPreset(readConfigInputs())
                populateConfigInputs(updated)
                appendLog("Filled Studio LSP testnet preset in Config form (tap Save Config to apply)")
            }
        }
        val saveConfigButton = Button(this).apply {
            text = "Save Config"
            setOnClickListener {
                val overrides = readConfigInputs()
                val err = RuntimeConfigStore.validate(overrides)
                if (err != null) {
                    appendLog("Config validation ERROR: $err")
                    return@setOnClickListener
                }
                RuntimeConfigStore.save(this@MainActivity, overrides)
                val syncResult = FiberRuntime.syncConfigFile(this@MainActivity)
                if (syncResult.success) {
                    appendLog("Config saved (${RuntimeConfigStore.redactedSummary(overrides)})")
                    if (overrides.disableBuiltInWatchtower && overrides.standaloneWatchtowerRpcUrl.trim().isEmpty()) {
                        appendLog("WARNING: disable_built_in_watchtower=true without standalone_watchtower_rpc_url will fail start()")
                    }
                    val snap = FiberRuntime.currentState()
                    if (snap.running || snap.preparing || snap.ckbReady) {
                        appendLog("Note: node/light-client already active; force-stop or restart process for config changes to take effect")
                    }
                } else {
                    appendLog("Save Config ERROR: ${syncResult.error}")
                }
            }
        }
        val resetConfigButton = Button(this).apply {
            text = "Reset Config"
            setOnClickListener {
                val cleared = RuntimeConfigStore.reset(this@MainActivity)
                populateConfigInputs(cleared)
                val syncResult = FiberRuntime.syncConfigFile(this@MainActivity)
                appendLog(
                    if (syncResult.success) {
                        "Config overrides reset to default asset config"
                    } else {
                        "Reset Config ERROR: ${syncResult.error}"
                    },
                )
            }
        }
        btnRow.addView(studioPresetButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnRow.addView(saveConfigButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnRow.addView(resetConfigButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(btnRow)

        populateConfigInputs(RuntimeConfigStore.load(this))
        return panel
    }

    private fun populateConfigInputs(overrides: RuntimeConfigStore.RuntimeConfigOverrides) {
        jitLspPubkeyInput.setText(overrides.jitLspPubkey)
        jitMaxAmountInput.setText(overrides.jitMaxAmountShannons)
        jitMaxOpenFeeInput.setText(overrides.jitMaxOpenFeeShannons)
        disableSyncGraphCheckBox.isChecked = overrides.disableSyncNetworkGraph
        disableBuiltInWatchtowerCheckBox.isChecked = overrides.disableBuiltInWatchtower
        watchtowerUrlInput.setText(overrides.standaloneWatchtowerRpcUrl)
        watchtowerTokenInput.setText(overrides.standaloneWatchtowerToken)
        livenessUrlInput.setText(overrides.peerFundingLivenessRpcUrl)
        lagToleranceInput.setText(overrides.operationalLagTolerance)
        historyStartBlockInput.setText(overrides.historyStartBlock)
    }

    private fun readConfigInputs(): RuntimeConfigStore.RuntimeConfigOverrides =
        RuntimeConfigStore.RuntimeConfigOverrides(
            jitLspPubkey = jitLspPubkeyInput.text?.toString().orEmpty(),
            jitMaxAmountShannons = jitMaxAmountInput.text?.toString().orEmpty(),
            jitMaxOpenFeeShannons = jitMaxOpenFeeInput.text?.toString().orEmpty(),
            disableSyncNetworkGraph = disableSyncGraphCheckBox.isChecked,
            disableBuiltInWatchtower = disableBuiltInWatchtowerCheckBox.isChecked,
            standaloneWatchtowerRpcUrl = watchtowerUrlInput.text?.toString().orEmpty(),
            standaloneWatchtowerToken = watchtowerTokenInput.text?.toString().orEmpty(),
            peerFundingLivenessRpcUrl = livenessUrlInput.text?.toString().orEmpty(),
            operationalLagTolerance = lagToleranceInput.text?.toString().orEmpty(),
            historyStartBlock = historyStartBlockInput.text?.toString().orEmpty(),
        )

    private fun buildPeersPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 8, 0, 8)
        }

        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        peerMultiaddrInput = smallInput("Peer multiaddr (/ip4/.../p2p/...)").apply {
            setText(RuntimeConfigStore.STUDIO_LSP_TESTNET_MULTIADDR)
        }
        savePeerCheckBox = CheckBox(this).apply {
            text = "Save"
            textSize = 11f
            isChecked = true
        }
        inputRow.addView(peerMultiaddrInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        inputRow.addView(savePeerCheckBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        panel.addView(inputRow)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        connectPeerButton = Button(this).apply {
            text = "Connect Peer"
            setOnClickListener {
                val addr = peerMultiaddrInput.text?.toString().orEmpty()
                val save = savePeerCheckBox.isChecked
                runRpc("connectPeer") { FiberRuntime.connectPeer(addr, save) }
            }
        }
        listPeersButton = Button(this).apply {
            text = "List Peers"
            setOnClickListener {
                runRpc("listPeers") { FiberRuntime.listPeers() }
            }
        }
        val fillStudioPeerButton = Button(this).apply {
            text = "Fill Studio LSP"
            setOnClickListener {
                peerMultiaddrInput.setText(RuntimeConfigStore.STUDIO_LSP_TESTNET_MULTIADDR)
            }
        }
        btnRow.addView(connectPeerButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnRow.addView(listPeersButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnRow.addView(fillStudioPeerButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(btnRow)
        return panel
    }

    private fun buildPayPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 8, 0, 8)
        }

        payInvoiceInput = smallInput("invoice (fibt1...)")
        trampolineHopsInput = smallInput("trampoline_hops JSON (e.g. [\"032329...\"])")
        payAmountInput = smallInput("amount CKB (optional)")
        payMaxFeeInput = smallInput("max fee CKB (optional)")
        payDryRunCheckBox = CheckBox(this).apply {
            text = "dry_run"
            textSize = 11f
        }

        panel.addView(payInvoiceInput)
        panel.addView(trampolineHopsInput)

        val payOptionsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        payOptionsRow.addView(payAmountInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        payOptionsRow.addView(payMaxFeeInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        payOptionsRow.addView(payDryRunCheckBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        panel.addView(payOptionsRow)

        val payRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sendPaymentButton = Button(this).apply {
            text = "Send Payment"
            setOnClickListener {
                val invoice = payInvoiceInput.text?.toString()
                val amount = payAmountInput.text?.toString()
                val maxFee = payMaxFeeInput.text?.toString()
                val trampoline = trampolineHopsInput.text?.toString()
                val dryRun = payDryRunCheckBox.isChecked
                runRpc(
                    "sendPayment",
                    onSuccess = { payload -> updatePaymentHashFromResult(payload) },
                ) {
                    FiberRuntime.sendPayment(invoice, null, amount, maxFee, trampoline, dryRun)
                }
            }
        }
        listPaymentsButton = Button(this).apply {
            text = "List Payments"
            setOnClickListener {
                runRpc("listPayments") { FiberRuntime.listPayments() }
            }
        }
        payRow1.addView(sendPaymentButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        payRow1.addView(listPaymentsButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(payRow1)

        hopsInfoInput = smallInput("hops_info JSON (for build_router)")
        routerJsonInput = smallInput("router JSON array (for send_payment_with_router)")
        paymentHashInput = smallInput("payment_hash (0x... for get_payment)")
        panel.addView(hopsInfoInput)
        panel.addView(routerJsonInput)
        panel.addView(paymentHashInput)

        val payRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buildRouterButton = Button(this).apply {
            text = "Build Router"
            setOnClickListener {
                val hopsJson = hopsInfoInput.text?.toString().orEmpty()
                val amount = payAmountInput.text?.toString()
                runRpc(
                    "buildRouter",
                    onSuccess = { payload ->
                        runCatching {
                            val hops = JSONObject(payload).optJSONArray("router_hops")?.toString()
                            if (!hops.isNullOrEmpty()) {
                                routerJsonInput.setText(hops)
                            }
                        }
                    },
                ) { FiberRuntime.buildRouter(hopsJson, amount) }
            }
        }
        sendWithRouterButton = Button(this).apply {
            text = "Send w/ Router"
            setOnClickListener {
                val router = routerJsonInput.text?.toString().orEmpty()
                val invoice = payInvoiceInput.text?.toString()
                val hash = paymentHashInput.text?.toString()
                val dryRun = payDryRunCheckBox.isChecked
                runRpc(
                    "sendPaymentWithRouter",
                    onSuccess = { payload -> updatePaymentHashFromResult(payload) },
                ) {
                    FiberRuntime.sendPaymentWithRouter(router, invoice, hash, dryRun)
                }
            }
        }
        getPaymentButton = Button(this).apply {
            text = "Get Payment"
            setOnClickListener {
                val hash = paymentHashInput.text?.toString().orEmpty()
                runRpc("getPayment") { FiberRuntime.getPayment(hash) }
            }
        }
        payRow2.addView(buildRouterButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        payRow2.addView(sendWithRouterButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        payRow2.addView(getPaymentButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(payRow2)

        return panel
    }

    private fun updatePaymentHashFromResult(payload: String) {
        runCatching {
            val hash = JSONObject(payload).optString("payment_hash", "")
            if (hash.isNotEmpty()) {
                paymentHashInput.setText(hash)
            }
        }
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
