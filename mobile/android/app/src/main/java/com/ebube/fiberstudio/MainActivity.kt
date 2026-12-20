package com.ebube.fiberstudio

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.json.JSONObject
import java.io.File
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val rpcExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val pendingEventRefresh = Runnable {
        if (FiberRuntime.currentState().running) {
            refreshAllNodeData()
        }
    }

    private lateinit var mainScrollView: ScrollView
    private lateinit var headerVersionText: TextView
    private lateinit var headerStatusPill: TextView

    // Node & Sync card
    private lateinit var cardNode: View
    private lateinit var nodeGuidanceText: TextView
    private lateinit var syncProgressGroup: View
    private lateinit var syncProgressTitle: TextView
    private lateinit var syncProgressBar: LinearProgressIndicator
    private lateinit var syncProgressDetail: TextView
    private lateinit var primaryLifecycleButton: Button
    private lateinit var cancelPrepareButton: Button
    private lateinit var refreshOverviewButton: Button
    private lateinit var metricsContainer: View
    private lateinit var metricBalanceValue: TextView
    private lateinit var metricChannelValue: TextView
    private lateinit var metricPeersValue: TextView
    private lateinit var nodePubkeyText: TextView
    private lateinit var copyNodePubkeyButton: Button
    private lateinit var readinessText: TextView

    // Wallet card
    private lateinit var cardWallet: View
    private lateinit var walletKeyBadge: TextView
    private lateinit var walletEmptyGroup: View
    private lateinit var generateFirstKeyButton: Button
    private lateinit var walletActiveGroup: View
    private lateinit var fundingAddressView: TextView
    private lateinit var copyAddressButton: Button
    private lateinit var shareAddressButton: Button
    private lateinit var toggleWalletQrButton: Button
    private lateinit var walletQrContainer: View
    private lateinit var walletQrImage: ImageView
    private lateinit var toggleKeyDrawerButton: Button
    private lateinit var keyDrawerContainer: View
    private lateinit var keyInput: EditText
    private lateinit var saveKeyButton: Button
    private lateinit var generateKeyButton: Button

    // Receive card
    private lateinit var cardReceive: View
    private lateinit var invoiceAmountInput: EditText
    private lateinit var invoiceDescriptionInput: EditText
    private lateinit var standardInvoiceCheckBox: CheckBox
    private lateinit var newInvoiceButton: Button
    private lateinit var invoiceResultGroup: View
    private lateinit var invoiceQrImage: ImageView
    private lateinit var invoiceValueText: TextView
    private lateinit var copyInvoiceButton: Button
    private lateinit var shareInvoiceButton: Button

    // Pay card
    private lateinit var cardPay: View
    private lateinit var payInvoiceInput: EditText
    private lateinit var pasteInvoiceButton: Button
    private lateinit var payAmountInput: EditText
    private lateinit var sendPaymentButton: Button
    private lateinit var paymentResultCard: View
    private lateinit var paymentResultStatusText: TextView
    private lateinit var paymentResultFeeText: TextView
    private lateinit var paymentResultHashText: TextView
    private lateinit var paymentResultErrorText: TextView
    private lateinit var listPaymentsButton: Button
    private lateinit var paymentsListContainer: LinearLayout
    private lateinit var togglePayAdvancedButton: Button
    private lateinit var payAdvancedContainer: View
    private lateinit var trampolineHopsInput: EditText
    private lateinit var payMaxFeeInput: EditText
    private lateinit var payDryRunCheckBox: CheckBox
    private lateinit var hopsInfoInput: EditText
    private lateinit var routerJsonInput: EditText
    private lateinit var paymentHashInput: EditText
    private lateinit var buildRouterButton: Button
    private lateinit var sendWithRouterButton: Button
    private lateinit var getPaymentButton: Button

    // Channels card
    private lateinit var cardChannels: View
    private lateinit var includeClosedCheckBox: CheckBox
    private lateinit var listChannelsButton: Button
    private lateinit var channelsListContainer: LinearLayout

    // Peers card
    private lateinit var cardPeers: View
    private lateinit var listPeersButton: Button
    private lateinit var connectStudioLspButton: Button
    private lateinit var peersListContainer: LinearLayout
    private lateinit var toggleCustomPeerButton: Button
    private lateinit var customPeerContainer: View
    private lateinit var peerMultiaddrInput: EditText
    private lateinit var savePeerCheckBox: CheckBox
    private lateinit var connectPeerButton: Button

    // Config card
    private lateinit var cardConfig: View
    private lateinit var configHeaderRow: View
    private lateinit var configStatusBadge: TextView
    private lateinit var configChevron: TextView
    private lateinit var configContainer: View
    private lateinit var studioPresetButton: Button
    private lateinit var disableJitCheckBox: CheckBox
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
    private lateinit var saveConfigButton: Button
    private lateinit var resetConfigButton: Button

    // Logs card
    private lateinit var cardLogs: View
    private lateinit var logsHeaderRow: View
    private lateinit var copyLogButton: Button
    private lateinit var clearLogButton: Button
    private lateinit var logsChevron: TextView
    private lateinit var latestLogPreviewText: TextView
    private lateinit var logScrollView: ScrollView
    private lateinit var logView: TextView

    private var currentFundingAddress: String? = null
    private var currentNodePubkey: String? = null
    private var lastInvoice: String? = null
    private var walletBirthdayStartBlock: Long? = null
    private var lastPrepareProgress: FiberFormatters.PrepareProgress? = null
    private var wasRunning = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            appendLog("POST_NOTIFICATIONS permission: $granted")
        }

    private val prepareListener = FiberNative.CkbPrepareListener { status, resultJson ->
        runOnUiThread {
            appendLog("prepare_cb(status=$status): $resultJson")
            val progress = FiberFormatters.parsePrepareProgress(
                status,
                resultJson,
                walletBirthdayStartBlock,
            )
            if (progress.historyStartBlock != null) {
                walletBirthdayStartBlock = progress.historyStartBlock
            }
            lastPrepareProgress = progress
            renderSyncProgress(FiberRuntime.currentState(), progress)
        }
    }

    private val eventListener = FiberNative.NativeEventListener { eventJson ->
        runOnUiThread {
            appendLog("event: $eventJson")
            if (shouldRefreshForEvent(eventJson)) {
                mainHandler.removeCallbacks(pendingEventRefresh)
                mainHandler.postDelayed(pendingEventRefresh, EVENT_REFRESH_DEBOUNCE_MS)
            }
        }
    }

    private val serviceActionListener = FiberNodeService.ActionListener { action, result ->
        runOnUiThread {
            val detail = if (result.success) result.value ?: "ok" else result.error ?: "failed"
            appendLog("$action -> ${if (result.success) "OK" else "ERROR"}: $detail")
            if (!result.success) {
                Toast.makeText(this, detail, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val stateListener = FiberRuntime.StateListener { snapshot ->
        runOnUiThread {
            renderState(snapshot)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        requestNotificationPermissionIfNeeded()
        bindViews()
        setupInsets()
        setupNavigation()
        setupActions()

        FiberNative.addCkbPrepareListener(prepareListener)
        FiberNative.addNativeEventListener(eventListener)
        FiberNodeService.addActionListener(serviceActionListener)
        FiberRuntime.addStateListener(stateListener)

        refreshFundingAddress()
        renderChannelsEmpty("Start node to inspect channels")
        renderPeersEmpty("Start node to inspect connected peers")
        renderPaymentsEmpty("Start node to inspect recent payments")
        appendLog("--- session opened ---")
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(pendingEventRefresh)
        FiberNative.removeCkbPrepareListener(prepareListener)
        FiberNative.removeNativeEventListener(eventListener)
        FiberNodeService.removeActionListener(serviceActionListener)
        FiberRuntime.removeStateListener(stateListener)
        rpcExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun bindViews() {
        mainScrollView = findViewById(R.id.mainScrollView)
        headerVersionText = findViewById(R.id.headerVersionText)
        headerStatusPill = findViewById(R.id.headerStatusPill)
        headerVersionText.text = "Testnet · fiber-ffi ${FiberRuntime.version()}"

        cardNode = findViewById(R.id.cardNode)
        nodeGuidanceText = findViewById(R.id.nodeGuidanceText)
        syncProgressGroup = findViewById(R.id.syncProgressGroup)
        syncProgressTitle = findViewById(R.id.syncProgressTitle)
        syncProgressBar = findViewById(R.id.syncProgressBar)
        syncProgressDetail = findViewById(R.id.syncProgressDetail)
        primaryLifecycleButton = findViewById(R.id.primaryLifecycleButton)
        cancelPrepareButton = findViewById(R.id.cancelPrepareButton)
        refreshOverviewButton = findViewById(R.id.refreshOverviewButton)
        metricsContainer = findViewById(R.id.metricsContainer)
        metricBalanceValue = findViewById(R.id.metricBalanceValue)
        metricChannelValue = findViewById(R.id.metricChannelValue)
        metricPeersValue = findViewById(R.id.metricPeersValue)
        nodePubkeyText = findViewById(R.id.nodePubkeyText)
        copyNodePubkeyButton = findViewById(R.id.copyNodePubkeyButton)
        readinessText = findViewById(R.id.readinessText)

        cardWallet = findViewById(R.id.cardWallet)
        walletKeyBadge = findViewById(R.id.walletKeyBadge)
        walletEmptyGroup = findViewById(R.id.walletEmptyGroup)
        generateFirstKeyButton = findViewById(R.id.generateFirstKeyButton)
        walletActiveGroup = findViewById(R.id.walletActiveGroup)
        fundingAddressView = findViewById(R.id.fundingAddressView)
        copyAddressButton = findViewById(R.id.copyAddressButton)
        shareAddressButton = findViewById(R.id.shareAddressButton)
        toggleWalletQrButton = findViewById(R.id.toggleWalletQrButton)
        walletQrContainer = findViewById(R.id.walletQrContainer)
        walletQrImage = findViewById(R.id.walletQrImage)
        toggleKeyDrawerButton = findViewById(R.id.toggleKeyDrawerButton)
        keyDrawerContainer = findViewById(R.id.keyDrawerContainer)
        keyInput = findViewById(R.id.keyInput)
        saveKeyButton = findViewById(R.id.saveKeyButton)
        generateKeyButton = findViewById(R.id.generateKeyButton)

        cardReceive = findViewById(R.id.cardReceive)
        invoiceAmountInput = findViewById(R.id.invoiceAmountInput)
        invoiceDescriptionInput = findViewById(R.id.invoiceDescriptionInput)
        standardInvoiceCheckBox = findViewById(R.id.standardInvoiceCheckBox)
        newInvoiceButton = findViewById(R.id.newInvoiceButton)
        invoiceResultGroup = findViewById(R.id.invoiceResultGroup)
        invoiceQrImage = findViewById(R.id.invoiceQrImage)
        invoiceValueText = findViewById(R.id.invoiceValueText)
        copyInvoiceButton = findViewById(R.id.copyInvoiceButton)
        shareInvoiceButton = findViewById(R.id.shareInvoiceButton)

        cardPay = findViewById(R.id.cardPay)
        payInvoiceInput = findViewById(R.id.payInvoiceInput)
        pasteInvoiceButton = findViewById(R.id.pasteInvoiceButton)
        payAmountInput = findViewById(R.id.payAmountInput)
        sendPaymentButton = findViewById(R.id.sendPaymentButton)
        paymentResultCard = findViewById(R.id.paymentResultCard)
        paymentResultStatusText = findViewById(R.id.paymentResultStatusText)
        paymentResultFeeText = findViewById(R.id.paymentResultFeeText)
        paymentResultHashText = findViewById(R.id.paymentResultHashText)
        paymentResultErrorText = findViewById(R.id.paymentResultErrorText)
        listPaymentsButton = findViewById(R.id.listPaymentsButton)
        paymentsListContainer = findViewById(R.id.paymentsListContainer)
        togglePayAdvancedButton = findViewById(R.id.togglePayAdvancedButton)
        payAdvancedContainer = findViewById(R.id.payAdvancedContainer)
        trampolineHopsInput = findViewById(R.id.trampolineHopsInput)
        payMaxFeeInput = findViewById(R.id.payMaxFeeInput)
        payDryRunCheckBox = findViewById(R.id.payDryRunCheckBox)
        hopsInfoInput = findViewById(R.id.hopsInfoInput)
        routerJsonInput = findViewById(R.id.routerJsonInput)
        paymentHashInput = findViewById(R.id.paymentHashInput)
        buildRouterButton = findViewById(R.id.buildRouterButton)
        sendWithRouterButton = findViewById(R.id.sendWithRouterButton)
        getPaymentButton = findViewById(R.id.getPaymentButton)

        cardChannels = findViewById(R.id.cardChannels)
        includeClosedCheckBox = findViewById(R.id.includeClosedCheckBox)
        listChannelsButton = findViewById(R.id.listChannelsButton)
        channelsListContainer = findViewById(R.id.channelsListContainer)

        cardPeers = findViewById(R.id.cardPeers)
        listPeersButton = findViewById(R.id.listPeersButton)
        connectStudioLspButton = findViewById(R.id.connectStudioLspButton)
        peersListContainer = findViewById(R.id.peersListContainer)
        toggleCustomPeerButton = findViewById(R.id.toggleCustomPeerButton)
        customPeerContainer = findViewById(R.id.customPeerContainer)
        peerMultiaddrInput = findViewById(R.id.peerMultiaddrInput)
        savePeerCheckBox = findViewById(R.id.savePeerCheckBox)
        connectPeerButton = findViewById(R.id.connectPeerButton)
        peerMultiaddrInput.setText(RuntimeConfigStore.STUDIO_LSP_TESTNET_MULTIADDR)

        cardConfig = findViewById(R.id.cardConfig)
        configHeaderRow = findViewById(R.id.configHeaderRow)
        configStatusBadge = findViewById(R.id.configStatusBadge)
        configChevron = findViewById(R.id.configChevron)
        configContainer = findViewById(R.id.configContainer)
        studioPresetButton = findViewById(R.id.studioPresetButton)
        disableJitCheckBox = findViewById(R.id.disableJitCheckBox)
        jitLspPubkeyInput = findViewById(R.id.jitLspPubkeyInput)
        jitMaxAmountInput = findViewById(R.id.jitMaxAmountInput)
        jitMaxOpenFeeInput = findViewById(R.id.jitMaxOpenFeeInput)
        disableSyncGraphCheckBox = findViewById(R.id.disableSyncGraphCheckBox)
        disableBuiltInWatchtowerCheckBox = findViewById(R.id.disableBuiltInWatchtowerCheckBox)
        watchtowerUrlInput = findViewById(R.id.watchtowerUrlInput)
        watchtowerTokenInput = findViewById(R.id.watchtowerTokenInput)
        livenessUrlInput = findViewById(R.id.livenessUrlInput)
        lagToleranceInput = findViewById(R.id.lagToleranceInput)
        historyStartBlockInput = findViewById(R.id.historyStartBlockInput)
        saveConfigButton = findViewById(R.id.saveConfigButton)
        resetConfigButton = findViewById(R.id.resetConfigButton)

        cardLogs = findViewById(R.id.cardLogs)
        logsHeaderRow = findViewById(R.id.logsHeaderRow)
        copyLogButton = findViewById(R.id.copyLogButton)
        clearLogButton = findViewById(R.id.clearLogButton)
        logsChevron = findViewById(R.id.logsChevron)
        latestLogPreviewText = findViewById(R.id.latestLogPreviewText)
        logScrollView = findViewById(R.id.logScrollView)
        logView = findViewById(R.id.logView)

        val initialConfig = RuntimeConfigStore.load(this)
        populateConfigInputs(initialConfig)
        updateConfigStatusBadge(initialConfig)
    }

    private fun setupInsets() {
        val rootContainer = findViewById<View>(R.id.rootContainer)
        val stickyHeader = findViewById<View>(R.id.stickyHeader)
        val cardsContainer = findViewById<View>(R.id.cardsContainer)
        val screenPad = resources.getDimensionPixelSize(R.dimen.screen_padding)
        val headerPadTop = stickyHeader.paddingTop
        val headerPadBottom = stickyHeader.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { _, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            stickyHeader.setPadding(
                screenPad + safe.left,
                headerPadTop + safe.top,
                screenPad + safe.right,
                headerPadBottom,
            )
            cardsContainer.setPadding(
                screenPad + safe.left,
                screenPad,
                screenPad + safe.right,
                screenPad + safe.bottom,
            )
            insets
        }
    }

    private fun setupNavigation() {
        val jumps = listOf(
            R.id.navNode to cardNode,
            R.id.navWallet to cardWallet,
            R.id.navReceive to cardReceive,
            R.id.navPay to cardPay,
            R.id.navChannels to cardChannels,
            R.id.navPeers to cardPeers,
            R.id.navConfig to cardConfig,
            R.id.navLogs to cardLogs,
        )
        for ((buttonId, targetView) in jumps) {
            findViewById<View>(buttonId).setOnClickListener {
                if (targetView == cardConfig && configContainer.visibility != View.VISIBLE) {
                    toggleCardSection(configContainer, configChevron)
                }
                if (targetView == cardLogs && logScrollView.visibility != View.VISIBLE) {
                    toggleCardSection(logScrollView, logsChevron)
                }
                mainScrollView.post {
                    mainScrollView.smoothScrollTo(0, targetView.top)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupActions() {
        // Node lifecycle
        primaryLifecycleButton.setOnClickListener {
            val snap = FiberRuntime.currentState()
            if (!FiberRuntime.hasCkbKey(this)) {
                generateKeyWithConfirmationIfNeeded()
            } else if (snap.running) {
                appendLog("Calling fiber_stop via foreground service...")
                FiberNodeService.stopNode(this)
            } else {
                walletBirthdayStartBlock = null
                lastPrepareProgress = null
                appendLog("Calling startWithSync (prepare + auto-start) via foreground service...")
                FiberNodeService.startWithSync(this)
            }
        }
        cancelPrepareButton.setOnClickListener {
            appendLog("Calling fiber_cancel_prepare_ckb via foreground service...")
            FiberNodeService.cancelPrepareCkb(this)
        }
        refreshOverviewButton.setOnClickListener {
            refreshAllNodeData()
        }
        copyNodePubkeyButton.setOnClickListener {
            val pubkey = currentNodePubkey
            if (!pubkey.isNullOrEmpty()) {
                copyToClipboard("Node Pubkey", pubkey, "Copied node pubkey")
            }
        }

        // Wallet
        generateFirstKeyButton.setOnClickListener {
            generateKeyWithConfirmationIfNeeded()
        }
        generateKeyButton.setOnClickListener {
            generateKeyWithConfirmationIfNeeded()
        }
        saveKeyButton.setOnClickListener {
            val raw = keyInput.text?.toString().orEmpty()
            if (raw.trim().isEmpty()) {
                Toast.makeText(this, "Paste a 32-byte hex key first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            confirmIfKeyExists("Replace existing key?", "Saving a new key replaces your current testnet wallet key on this device.") {
                keyInput.text?.clear()
                rpcExecutor.execute {
                    val result = FiberRuntime.saveCkbPrivateKey(this@MainActivity, raw)
                    runOnUiThread { onKeyUpdated("Save key", result) }
                }
            }
        }
        copyAddressButton.setOnClickListener {
            val address = currentFundingAddress
            if (address != null) {
                copyToClipboard("CKB Funding Address", address, "Copied funding address")
            } else {
                toast("No funding address yet")
            }
        }
        shareAddressButton.setOnClickListener {
            val address = currentFundingAddress
            if (address != null) {
                shareText("CKB Testnet Address", address)
            } else {
                toast("No funding address yet")
            }
        }
        toggleWalletQrButton.setOnClickListener {
            val showing = walletQrContainer.visibility != View.VISIBLE
            walletQrContainer.visibility = if (showing) View.VISIBLE else View.GONE
            toggleWalletQrButton.text = if (showing) "Hide QR" else "Show QR"
            if (showing) {
                currentFundingAddress?.let { renderQrInto(it, walletQrImage, 360) }
            }
        }
        toggleKeyDrawerButton.setOnClickListener {
            val expanding = keyDrawerContainer.visibility != View.VISIBLE
            keyDrawerContainer.visibility = if (expanding) View.VISIBLE else View.GONE
            toggleKeyDrawerButton.text = if (expanding) "Import / Replace Key ▾" else "Import / Replace Key ▸"
        }

        // Receive
        newInvoiceButton.setOnClickListener {
            val amount = invoiceAmountInput.text?.toString().orEmpty()
            val description = invoiceDescriptionInput.text?.toString()
            val allowTrampoline = if (standardInvoiceCheckBox.isChecked) false else null
            runRpc(
                "newInvoice",
                onSuccess = { payload ->
                    val invoice = payload.trim()
                    if (invoice.isNotEmpty()) {
                        lastInvoice = invoice
                        invoiceValueText.text = invoice
                        invoiceResultGroup.visibility = View.VISIBLE
                        renderQrInto(invoice, invoiceQrImage, 420)
                    }
                },
                onError = { err -> toast(err) },
            ) { FiberRuntime.newInvoice(amount, description, allowTrampoline) }
        }
        copyInvoiceButton.setOnClickListener {
            val invoice = lastInvoice
            if (invoice != null) {
                copyToClipboard("Fiber Invoice", invoice, "Copied invoice")
            } else {
                toast("No invoice created yet")
            }
        }
        shareInvoiceButton.setOnClickListener {
            val invoice = lastInvoice
            if (invoice != null) {
                shareText("Fiber Testnet Invoice", invoice)
            } else {
                toast("No invoice created yet")
            }
        }

        // Pay
        pasteInvoiceButton.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val pasted = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            if (pasted.isNotEmpty()) {
                payInvoiceInput.setText(pasted)
            } else {
                toast("Clipboard is empty")
            }
        }
        sendPaymentButton.setOnClickListener {
            val invoice = payInvoiceInput.text?.toString()
            val amount = payAmountInput.text?.toString()
            val maxFee = payMaxFeeInput.text?.toString()
            val trampoline = trampolineHopsInput.text?.toString()
            val dryRun = payDryRunCheckBox.isChecked
            runRpc(
                "sendPayment",
                onSuccess = { payload ->
                    updatePaymentResultFromPayload(payload)
                    refreshPayments()
                    refreshChannels()
                },
                onError = { err ->
                    showPaymentErrorBanner(err)
                    toast(err)
                },
            ) {
                FiberRuntime.sendPayment(invoice, null, amount, maxFee, trampoline, dryRun)
            }
        }
        listPaymentsButton.setOnClickListener { refreshPayments() }
        togglePayAdvancedButton.setOnClickListener {
            val expanding = payAdvancedContainer.visibility != View.VISIBLE
            payAdvancedContainer.visibility = if (expanding) View.VISIBLE else View.GONE
            togglePayAdvancedButton.text = if (expanding) "Advanced Routing ▾" else "Advanced Routing ▸"
        }
        buildRouterButton.setOnClickListener {
            val hopsJson = hopsInfoInput.text?.toString().orEmpty()
            val amount = payAmountInput.text?.toString()
            runRpc(
                "buildRouter",
                onSuccess = { payload ->
                    runCatching {
                        val hops = JSONObject(payload).optJSONArray("router_hops")?.toString()
                        if (!hops.isNullOrEmpty()) {
                            routerJsonInput.setText(hops)
                            toast("Router hops populated")
                        }
                    }
                },
                onError = { err -> toast(err) },
            ) { FiberRuntime.buildRouter(hopsJson, amount) }
        }
        sendWithRouterButton.setOnClickListener {
            val router = routerJsonInput.text?.toString().orEmpty()
            val invoice = payInvoiceInput.text?.toString()
            val hash = paymentHashInput.text?.toString()
            val dryRun = payDryRunCheckBox.isChecked
            runRpc(
                "sendPaymentWithRouter",
                onSuccess = { payload ->
                    updatePaymentResultFromPayload(payload)
                    refreshPayments()
                    refreshChannels()
                },
                onError = { err ->
                    showPaymentErrorBanner(err)
                    toast(err)
                },
            ) {
                FiberRuntime.sendPaymentWithRouter(router, invoice, hash, dryRun)
            }
        }
        getPaymentButton.setOnClickListener {
            val hash = paymentHashInput.text?.toString().orEmpty()
            runRpc(
                "getPayment",
                onSuccess = { payload -> updatePaymentResultFromPayload(payload) },
                onError = { err -> toast(err) },
            ) { FiberRuntime.getPayment(hash) }
        }

        // Channels
        listChannelsButton.setOnClickListener { refreshChannels() }

        // Peers
        listPeersButton.setOnClickListener { refreshPeers() }
        connectStudioLspButton.setOnClickListener {
            runRpc(
                "connectPeer",
                onSuccess = {
                    toast("Connected to Studio Testnet LSP")
                    refreshPeers()
                    refreshNodeInfo()
                },
                onError = { err -> toast(err) },
            ) {
                FiberRuntime.connectPeer(RuntimeConfigStore.STUDIO_LSP_TESTNET_MULTIADDR, save = true)
            }
        }
        toggleCustomPeerButton.setOnClickListener {
            val expanding = customPeerContainer.visibility != View.VISIBLE
            customPeerContainer.visibility = if (expanding) View.VISIBLE else View.GONE
            toggleCustomPeerButton.text = if (expanding) "Connect Custom Peer ▾" else "Connect Custom Peer ▸"
        }
        connectPeerButton.setOnClickListener {
            val addr = peerMultiaddrInput.text?.toString().orEmpty()
            val save = savePeerCheckBox.isChecked
            runRpc(
                "connectPeer",
                onSuccess = {
                    toast("Peer connected")
                    refreshPeers()
                    refreshNodeInfo()
                },
                onError = { err -> toast(err) },
            ) { FiberRuntime.connectPeer(addr, save) }
        }

        // Config
        configHeaderRow.setOnClickListener {
            toggleCardSection(configContainer, configChevron)
        }
        disableJitCheckBox.setOnCheckedChangeListener { _, isChecked ->
            updateJitInputsEnabled(!isChecked)
        }
        studioPresetButton.setOnClickListener {
            val updated = RuntimeConfigStore.studioLspTestnetPreset(readConfigInputs())
            populateConfigInputs(updated)
            appendLog("Filled Studio LSP testnet preset in Config form (tap Save Config to apply)")
            toast("Preset filled — tap Save Config to apply")
        }
        saveConfigButton.setOnClickListener {
            val overrides = readConfigInputs()
            val err = RuntimeConfigStore.validate(overrides)
            if (err != null) {
                appendLog("Config validation ERROR: $err")
                toast(err)
                return@setOnClickListener
            }
            RuntimeConfigStore.save(this, overrides)
            updateConfigStatusBadge(overrides)
            val syncResult = FiberRuntime.syncConfigFile(this)
            if (syncResult.success) {
                appendLog("Config saved (${RuntimeConfigStore.redactedSummary(overrides)})")
                if (overrides.disableBuiltInWatchtower && overrides.standaloneWatchtowerRpcUrl.trim().isEmpty()) {
                    appendLog("WARNING: disable_built_in_watchtower=true without standalone_watchtower_rpc_url will fail start()")
                }
                val snap = FiberRuntime.currentState()
                if (snap.running || snap.preparing || snap.ckbReady) {
                    toast("Config saved. Restart app for changes to take effect.")
                    appendLog("Note: node/light-client already active; force-stop or restart process for config changes to take effect")
                } else {
                    toast("Config saved")
                }
            } else {
                appendLog("Save Config ERROR: ${syncResult.error}")
                toast(syncResult.error ?: "Save failed")
            }
        }
        resetConfigButton.setOnClickListener {
            val cleared = RuntimeConfigStore.reset(this)
            populateConfigInputs(cleared)
            updateConfigStatusBadge(cleared)
            val syncResult = FiberRuntime.syncConfigFile(this)
            if (syncResult.success) {
                appendLog("Config overrides reset to default asset config")
                toast("Config reset to defaults")
            } else {
                appendLog("Reset Config ERROR: ${syncResult.error}")
                toast(syncResult.error ?: "Reset failed")
            }
        }

        // Logs
        logsHeaderRow.setOnClickListener {
            toggleCardSection(logScrollView, logsChevron)
        }
        copyLogButton.setOnClickListener {
            val text = logView.text?.toString().orEmpty()
            if (text.isNotEmpty()) {
                copyToClipboard("Fiber Studio Logs", text, "Copied activity log")
            } else {
                toast("Log is empty")
            }
        }
        clearLogButton.setOnClickListener {
            logView.text = ""
            latestLogPreviewText.text = "Cleared"
        }
        logScrollView.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
                v.parent.requestDisallowInterceptTouchEvent(true)
            }
            false
        }
    }

    private fun toggleCardSection(body: View, chevron: TextView) {
        val expanding = body.visibility != View.VISIBLE
        body.visibility = if (expanding) View.VISIBLE else View.GONE
        chevron.text = if (expanding) "▾" else "▸"
    }

    private fun generateKeyWithConfirmationIfNeeded() {
        confirmIfKeyExists(
            "Replace existing key?",
            "Generating a new key overwrites the current testnet wallet key on this device. Existing funds/channels under the old key will no longer be accessible unless backed up.",
        ) {
            rpcExecutor.execute {
                val result = FiberRuntime.generateCkbPrivateKey(this@MainActivity)
                runOnUiThread { onKeyUpdated("Generate key", result) }
            }
        }
    }

    private fun confirmIfKeyExists(title: String, message: String, onConfirmed: () -> Unit) {
        if (!FiberRuntime.hasCkbKey(this)) {
            onConfirmed()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Replace") { _, _ -> onConfirmed() }
            .show()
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
                    walletEmptyGroup.visibility = View.VISIBLE
                    walletActiveGroup.visibility = View.GONE
                    walletKeyBadge.text = "No key"
                }
                return@execute
            }
            val result = FiberRuntime.deriveFundingAddress(this@MainActivity)
            runOnUiThread {
                if (result.success && result.value != null) {
                    currentFundingAddress = result.value
                    fundingAddressView.text = result.value
                    walletEmptyGroup.visibility = View.GONE
                    walletActiveGroup.visibility = View.VISIBLE
                    walletKeyBadge.text = "Ready"
                    if (walletQrContainer.visibility == View.VISIBLE) {
                        renderQrInto(result.value, walletQrImage, 360)
                    }
                } else {
                    currentFundingAddress = null
                    walletEmptyGroup.visibility = View.GONE
                    walletActiveGroup.visibility = View.VISIBLE
                    fundingAddressView.text = "Error: ${result.error}"
                    walletKeyBadge.text = "Error"
                }
            }
        }
    }

    private fun onKeyUpdated(action: String, result: FiberRuntime.NativeResult) {
        if (result.success && result.value != null) {
            currentFundingAddress = result.value
            fundingAddressView.text = result.value
            walletEmptyGroup.visibility = View.GONE
            walletActiveGroup.visibility = View.VISIBLE
            walletKeyBadge.text = "Ready"
            if (walletQrContainer.visibility == View.VISIBLE) {
                renderQrInto(result.value, walletQrImage, 360)
            }
            appendLog("$action -> OK; funding address: ${result.value}")
            toast("Wallet key updated")
        } else {
            appendLog("$action -> ERROR: ${result.error ?: "unknown error"}")
            toast(result.error ?: "Key update failed")
        }
        renderState(FiberRuntime.currentState())
    }

    private fun renderState(snapshot: FiberRuntime.StateSnapshot) {
        val hasKey = FiberRuntime.hasCkbKey(this)

        headerStatusPill.text = when {
            snapshot.running -> "Running"
            snapshot.cancelling -> "Cancelling"
            snapshot.preparing -> "Syncing"
            snapshot.ckbReady -> "Synced"
            hasKey -> "Ready"
            else -> "Setup"
        }
        val pillTextColor = when {
            snapshot.running || snapshot.ckbReady -> R.color.status_ok
            snapshot.preparing || snapshot.cancelling -> R.color.status_warn
            else -> R.color.text_primary
        }
        headerStatusPill.setTextColor(ContextCompat.getColor(this, pillTextColor))

        nodeGuidanceText.text = when {
            !hasKey -> "Step 1: Generate or import a testnet CKB key below."
            snapshot.cancelling -> "Cancelling CKB light client preparation…"
            snapshot.preparing -> "Syncing embedded CKB light client… Node will start automatically once synced."
            snapshot.running -> "Node is running and connected to Fiber testnet. Share an invoice in Receive or send in Pay."
            else -> "Step 2: Tap Start Node. First sync takes ~1–2 min, then the node starts and connects to Studio Testnet LSP automatically."
        }

        if (!hasKey) {
            primaryLifecycleButton.text = "Generate Testnet Key"
            primaryLifecycleButton.isEnabled = true
            cancelPrepareButton.visibility = View.GONE
            refreshOverviewButton.visibility = View.GONE
        } else if (snapshot.running) {
            primaryLifecycleButton.text = "Stop Node"
            primaryLifecycleButton.isEnabled = true
            cancelPrepareButton.visibility = View.GONE
            refreshOverviewButton.visibility = View.VISIBLE
        } else if (snapshot.preparing || snapshot.cancelling) {
            primaryLifecycleButton.text = if (snapshot.cancelling) "Cancelling…" else "Syncing…"
            primaryLifecycleButton.isEnabled = false
            cancelPrepareButton.visibility = View.VISIBLE
            cancelPrepareButton.isEnabled = snapshot.preparing && !snapshot.cancelling
            refreshOverviewButton.visibility = View.GONE
        } else {
            primaryLifecycleButton.text = "Start Node"
            primaryLifecycleButton.isEnabled = true
            cancelPrepareButton.visibility = View.GONE
            refreshOverviewButton.visibility = View.GONE
        }

        renderSyncProgress(snapshot, lastPrepareProgress)

        metricsContainer.visibility = if (snapshot.running) View.VISIBLE else View.GONE

        newInvoiceButton.isEnabled = snapshot.running
        listChannelsButton.isEnabled = snapshot.running
        connectStudioLspButton.isEnabled = snapshot.running
        connectPeerButton.isEnabled = snapshot.running
        listPeersButton.isEnabled = snapshot.running
        sendPaymentButton.isEnabled = snapshot.running
        listPaymentsButton.isEnabled = snapshot.running
        buildRouterButton.isEnabled = snapshot.running
        sendWithRouterButton.isEnabled = snapshot.running
        getPaymentButton.isEnabled = snapshot.running

        if (snapshot.running && !wasRunning) {
            refreshAllNodeData()
        } else if (!snapshot.running && wasRunning) {
            currentNodePubkey = null
            renderChannelsEmpty("Start node to inspect channels")
            renderPeersEmpty("Start node to inspect connected peers")
            renderPaymentsEmpty("Start node to inspect recent payments")
        }
        wasRunning = snapshot.running
    }

    private fun renderSyncProgress(
        snapshot: FiberRuntime.StateSnapshot,
        progress: FiberFormatters.PrepareProgress?,
    ) {
        val show = !snapshot.running && (snapshot.preparing || snapshot.cancelling || snapshot.ckbReady || progress?.status == "failed")
        if (!show) {
            syncProgressGroup.visibility = View.GONE
            return
        }
        syncProgressGroup.visibility = View.VISIBLE
        if (snapshot.cancelling) {
            syncProgressTitle.text = "Cancelling CKB sync…"
            syncProgressDetail.text = "Waiting for light client to stop"
            syncProgressBar.isIndeterminate = true
            return
        }
        if (progress != null) {
            syncProgressTitle.text = progress.title
            syncProgressDetail.text = progress.detail
            val pct = progress.percent
            if (pct != null) {
                syncProgressBar.isIndeterminate = false
                syncProgressBar.setProgressCompat(pct, true)
            } else {
                syncProgressBar.isIndeterminate = true
            }
        } else if (snapshot.ckbReady) {
            syncProgressTitle.text = "Light client synced"
            syncProgressDetail.text = "Ready to start Fiber node"
            syncProgressBar.isIndeterminate = false
            syncProgressBar.setProgressCompat(100, true)
        } else {
            syncProgressTitle.text = "Starting CKB light client…"
            syncProgressDetail.text = "Connecting to testnet peers"
            syncProgressBar.isIndeterminate = true
        }
    }

    private fun refreshAllNodeData() {
        refreshNodeInfo()
        refreshReadiness()
        refreshBalance()
        refreshChannels()
        refreshPeers()
        refreshPayments()
    }

    private fun refreshNodeInfo() {
        runRpc("nodeInfo", onSuccess = { payload ->
            val info = FiberFormatters.parseNodeInfo(payload) ?: return@runRpc
            currentNodePubkey = info.pubkey
            nodePubkeyText.text = "Node ID: ${FiberFormatters.truncateMiddle(info.pubkey, 14, 10)}"
            metricPeersValue.text = info.peersCount.toString()
        }) { FiberRuntime.nodeInfo() }
    }

    private fun refreshReadiness() {
        runRpc("ckbReadiness", onSuccess = { payload ->
            val r = FiberFormatters.parseCkbReadiness(payload) ?: return@runRpc
            readinessText.text = if (r.ready) {
                "Chain synced · block #${FiberFormatters.formatBlockNumber(r.indexedBlock)} (lag ${r.lag ?: 0})"
            } else {
                "Chain syncing · indexed #${FiberFormatters.formatBlockNumber(r.indexedBlock)} / tip #${FiberFormatters.formatBlockNumber(r.tipBlock)} (lag ${r.lag ?: "?"})"
            }
        }) { FiberRuntime.ckbReadiness() }
    }

    private fun refreshBalance() {
        runRpc("ckbBalance", onSuccess = { payload ->
            val b = FiberFormatters.parseCkbBalance(payload) ?: return@runRpc
            metricBalanceValue.text = b.capacityCkb
        }, onError = {
            metricBalanceValue.text = "Syncing…"
        }) { FiberRuntime.ckbBalance() }
    }

    private fun refreshChannels() {
        val includeClosed = includeClosedCheckBox.isChecked
        runRpc("listChannels", onSuccess = { payload ->
            val channels = FiberFormatters.parseChannels(payload)
            renderChannels(channels)
        }) { FiberRuntime.listChannels(includeClosed) }
    }

    private fun refreshPeers() {
        runRpc("listPeers", onSuccess = { payload ->
            val peers = FiberFormatters.parsePeers(payload)
            renderPeers(peers)
            metricPeersValue.text = peers.size.toString()
        }) { FiberRuntime.listPeers() }
    }

    private fun refreshPayments() {
        runRpc("listPayments", onSuccess = { payload ->
            val payments = FiberFormatters.parsePayments(payload)
            renderPayments(payments)
        }) { FiberRuntime.listPayments(10L) }
    }

    private fun renderChannels(channels: List<FiberFormatters.ChannelSummary>) {
        channelsListContainer.removeAllViews()
        if (channels.isEmpty()) {
            metricChannelValue.text = "0 CKB"
            renderChannelsEmpty(
                "No channels yet. Create and share an invoice in Receive to open a 0-CKB JIT channel automatically via Studio Testnet LSP.",
            )
            return
        }
        var totalLocal = BigInteger.ZERO
        var totalRemote = BigInteger.ZERO
        for (ch in channels) {
            totalLocal = totalLocal.add(ch.localShannons)
            totalRemote = totalRemote.add(ch.remoteShannons)
            channelsListContainer.addView(buildChannelItemView(ch))
        }
        metricChannelValue.text =
            "${FiberFormatters.shannonsToCkbString(totalLocal)} / ${FiberFormatters.shannonsToCkbString(totalRemote)}"
    }

    private fun renderChannelsEmpty(message: String) {
        channelsListContainer.removeAllViews()
        channelsListContainer.addView(buildEmptyTextView(message))
    }

    private fun buildChannelItemView(ch: FiberFormatters.ChannelSummary): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_tile)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val stateView = TextView(this).apply {
            text = ch.stateName
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (ch.stateName == "ChannelReady") R.color.status_ok else R.color.status_warn,
                ),
            )
        }
        val visibilityView = TextView(this).apply {
            text = if (ch.isPublic) "Public" else "Private"
            textSize = 11f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_tertiary))
        }
        topRow.addView(stateView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(visibilityView)
        box.addView(topRow)

        val balancesView = TextView(this).apply {
            text = "Local (spendable): ${ch.localCkb}  ·  Remote (inbound): ${ch.remoteCkb}"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setPadding(0, dp(4), 0, dp(2))
        }
        box.addView(balancesView)

        val metaView = TextView(this).apply {
            text = "Peer ${FiberFormatters.truncateMiddle(ch.peerPubkey, 10, 8)} · ID ${FiberFormatters.truncateMiddle(ch.channelId, 10, 6)}"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
        }
        box.addView(metaView)

        if (!ch.failureDetail.isNullOrEmpty()) {
            val errView = TextView(this).apply {
                text = ch.failureDetail
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_err))
                setPadding(0, dp(4), 0, 0)
            }
            box.addView(errView)
        }
        return box
    }

    private fun renderPeers(peers: List<FiberFormatters.PeerSummary>) {
        peersListContainer.removeAllViews()
        if (peers.isEmpty()) {
            renderPeersEmpty("No peers connected yet. Tap Connect Studio Testnet LSP above.")
            return
        }
        for (peer in peers) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_tile)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6) }
            }
            val pubView = TextView(this).apply {
                text = FiberFormatters.truncateMiddle(peer.pubkey, 14, 10)
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            }
            val addrView = TextView(this).apply {
                text = peer.address
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                setTextIsSelectable(true)
            }
            box.addView(pubView)
            box.addView(addrView)
            peersListContainer.addView(box)
        }
    }

    private fun renderPeersEmpty(message: String) {
        peersListContainer.removeAllViews()
        peersListContainer.addView(buildEmptyTextView(message))
    }

    private fun renderPayments(payments: List<FiberFormatters.PaymentSummary>) {
        paymentsListContainer.removeAllViews()
        if (payments.isEmpty()) {
            renderPaymentsEmpty("No payments yet.")
            return
        }
        for (payment in payments.take(5)) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_tile)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6) }
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val statusView = TextView(this).apply {
                text = payment.status
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@MainActivity, paymentStatusColor(payment.status)))
            }
            val feeView = TextView(this).apply {
                text = "Fee ${payment.feeCkb}"
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            }
            row.addView(statusView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(feeView)
            box.addView(row)

            val hashView = TextView(this).apply {
                text = FiberFormatters.truncateMiddle(payment.paymentHash, 14, 10)
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_tertiary))
            }
            box.addView(hashView)

            if (!payment.failedError.isNullOrEmpty()) {
                val errView = TextView(this).apply {
                    text = payment.failedError
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_err))
                }
                box.addView(errView)
            }
            paymentsListContainer.addView(box)
        }
    }

    private fun renderPaymentsEmpty(message: String) {
        paymentsListContainer.removeAllViews()
        paymentsListContainer.addView(buildEmptyTextView(message))
    }

    private fun buildEmptyTextView(message: String): TextView =
        TextView(this).apply {
            text = message
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_tertiary))
            setPadding(0, dp(4), 0, dp(4))
        }

    private fun updatePaymentResultFromPayload(payload: String) {
        val summary = FiberFormatters.parsePayment(payload) ?: return
        if (summary.paymentHash.isNotEmpty()) {
            paymentHashInput.setText(summary.paymentHash)
        }
        paymentResultCard.visibility = View.VISIBLE
        paymentResultStatusText.text = "Payment: ${summary.status}"
        paymentResultStatusText.setTextColor(ContextCompat.getColor(this, paymentStatusColor(summary.status)))
        paymentResultFeeText.text = "Fee: ${summary.feeCkb}"
        paymentResultHashText.text = "Hash: ${FiberFormatters.truncateMiddle(summary.paymentHash, 16, 12)}"
        if (!summary.failedError.isNullOrEmpty()) {
            paymentResultErrorText.visibility = View.VISIBLE
            paymentResultErrorText.text = summary.failedError
        } else {
            paymentResultErrorText.visibility = View.GONE
        }
    }

    private fun showPaymentErrorBanner(error: String) {
        paymentResultCard.visibility = View.VISIBLE
        paymentResultStatusText.text = "Payment Error"
        paymentResultStatusText.setTextColor(ContextCompat.getColor(this, R.color.status_err))
        paymentResultFeeText.text = ""
        paymentResultHashText.text = ""
        paymentResultErrorText.visibility = View.VISIBLE
        paymentResultErrorText.text = error
    }

    private fun paymentStatusColor(status: String): Int = when (status.lowercase(Locale.US)) {
        "success" -> R.color.status_ok
        "failed" -> R.color.status_err
        else -> R.color.status_warn
    }

    private fun renderQrInto(content: String, imageView: ImageView, sizePx: Int) {
        rpcExecutor.execute {
            val bitmap = QrCodeGenerator.generate(content, sizePx)
            runOnUiThread {
                if (bitmap != null) {
                    imageView.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun updateJitInputsEnabled(enabled: Boolean) {
        jitLspPubkeyInput.isEnabled = enabled
        jitMaxAmountInput.isEnabled = enabled
        jitMaxOpenFeeInput.isEnabled = enabled
        val alpha = if (enabled) 1.0f else 0.5f
        jitLspPubkeyInput.alpha = alpha
        jitMaxAmountInput.alpha = alpha
        jitMaxOpenFeeInput.alpha = alpha
    }

    private fun populateConfigInputs(overrides: RuntimeConfigStore.RuntimeConfigOverrides) {
        disableJitCheckBox.isChecked = overrides.disableJit
        jitLspPubkeyInput.setText(overrides.jitLspPubkey)
        jitMaxAmountInput.setText(overrides.jitMaxAmountShannons)
        jitMaxOpenFeeInput.setText(overrides.jitMaxOpenFeeShannons)
        updateJitInputsEnabled(!overrides.disableJit)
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
            disableJit = disableJitCheckBox.isChecked,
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

    private fun updateConfigStatusBadge(overrides: RuntimeConfigStore.RuntimeConfigOverrides) {
        val isPresetOrCustom = overrides != RuntimeConfigStore.RuntimeConfigOverrides()
        configStatusBadge.text = if (isPresetOrCustom) "Customized" else "Studio LSP"
    }

    private fun shouldRefreshForEvent(eventJson: String): Boolean =
        REFRESH_EVENTS.any { eventJson.contains(it) }

    private fun runRpc(
        name: String,
        onSuccess: ((String) -> Unit)? = null,
        onError: ((String) -> Unit)? = null,
        call: () -> FiberRuntime.NativeResult,
    ) {
        rpcExecutor.execute {
            val result = call()
            runOnUiThread {
                val payload = if (result.success) result.value ?: "" else result.error ?: "unknown error"
                appendLog("$name -> ${if (result.success) "OK" else "ERROR"}\n$payload")
                if (result.success) {
                    onSuccess?.invoke(payload)
                } else {
                    onError?.invoke(payload)
                }
            }
        }
    }

    private fun copyToClipboard(label: String, text: String, toastMessage: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        appendLog("$toastMessage to clipboard")
        toast(toastMessage)
    }

    private fun shareText(subject: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, subject))
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun appendLog(message: String) {
        val timestamp = timeFormat.format(Date())
        val line = "[$timestamp] $message\n"
        android.util.Log.e("FiberDebug", "[$timestamp] $message")
        runCatching {
            File(filesDir, "debug.log").appendText(line)
        }
        latestLogPreviewText.text = "[$timestamp] ${message.lineSequence().firstOrNull().orEmpty()}"
        logView.append(line)
        if (logScrollView.visibility == View.VISIBLE) {
            logScrollView.post {
                logScrollView.fullScroll(ScrollView.FOCUS_DOWN)
            }
        }
    }

    companion object {
        private const val EVENT_REFRESH_DEBOUNCE_MS = 1500L
        private val REFRESH_EVENTS = listOf(
            "NetworkStarted",
            "PeerConnected",
            "PeerDisconnected",
            "ChannelCreated",
            "ChannelReady",
            "ChannelClosed",
            "PreimageRemoved",
        )
    }
}
