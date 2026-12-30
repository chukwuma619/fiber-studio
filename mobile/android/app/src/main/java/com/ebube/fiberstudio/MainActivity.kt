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
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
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
    private lateinit var jitFirstReceiveHint: TextView
    private lateinit var newInvoiceButton: Button
    private lateinit var invoiceResultGroup: View
    private lateinit var invoiceQrImage: ImageView
    private lateinit var invoiceValueText: TextView
    private lateinit var copyInvoiceButton: Button
    private lateinit var shareInvoiceButton: Button

    // Pay card
    private lateinit var cardPay: View
    private lateinit var payInvoiceInput: EditText
    private lateinit var scanInvoiceButton: Button
    private lateinit var pasteInvoiceButton: Button
    private lateinit var sendPaymentButton: Button
    private lateinit var paymentResultCard: View
    private lateinit var paymentResultStatusText: TextView
    private lateinit var paymentResultFeeText: TextView
    private lateinit var paymentResultHashText: TextView
    private lateinit var paymentResultErrorText: TextView
    private lateinit var listPaymentsButton: Button
    private lateinit var paymentsListContainer: LinearLayout

    // Channels card
    private lateinit var cardChannels: View
    private lateinit var listChannelsButton: Button
    private lateinit var openChannelAmountInput: EditText
    private lateinit var openChannelPreset250: Button
    private lateinit var openChannelPreset500: Button
    private lateinit var openChannelPreset1000: Button
    private lateinit var openChannelPreviewText: TextView
    private lateinit var openChannelButton: Button
    private lateinit var openChannelStatusText: TextView
    private lateinit var channelsListContainer: LinearLayout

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
    private var lastBalance: FiberFormatters.BalanceSummary? = null
    private var isOpeningChannel = false
    private var wasRunning = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            appendLog("POST_NOTIFICATIONS permission: $granted")
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            appendLog("CAMERA permission: $granted")
            if (!granted) {
                toast("Camera denied — choose a QR photo or paste the invoice.")
            }
            launchQrScanner()
        }

    private val qrScanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) {
                return@registerForActivityResult
            }
            val invoice = result.data
                ?.getStringExtra(QrScannerActivity.EXTRA_SCANNED_INVOICE)
                ?.trim()
                .orEmpty()
            if (invoice.isEmpty()) {
                return@registerForActivityResult
            }
            payInvoiceInput.setText(invoice)
            mainScrollView.post {
                mainScrollView.smoothScrollTo(0, cardPay.top)
            }
            if (FiberRuntime.currentState().running) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Pay scanned invoice?")
                    .setMessage(FiberFormatters.truncateMiddle(invoice, 22, 14))
                    .setNegativeButton("Fill Only", null)
                    .setPositiveButton("Pay Now") { _, _ ->
                        sendPaymentForInvoice(invoice)
                    }
                    .show()
            } else {
                toast("Invoice scanned — start node to pay")
            }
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
            if (!result.success && action != "connectStudioLsp") {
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
        updateOpenChannelPreview()
        renderChannelsEmpty("Start node to inspect channels")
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
        jitFirstReceiveHint = findViewById(R.id.jitFirstReceiveHint)
        newInvoiceButton = findViewById(R.id.newInvoiceButton)
        invoiceResultGroup = findViewById(R.id.invoiceResultGroup)
        invoiceQrImage = findViewById(R.id.invoiceQrImage)
        invoiceValueText = findViewById(R.id.invoiceValueText)
        copyInvoiceButton = findViewById(R.id.copyInvoiceButton)
        shareInvoiceButton = findViewById(R.id.shareInvoiceButton)

        cardPay = findViewById(R.id.cardPay)
        payInvoiceInput = findViewById(R.id.payInvoiceInput)
        scanInvoiceButton = findViewById(R.id.scanInvoiceButton)
        pasteInvoiceButton = findViewById(R.id.pasteInvoiceButton)
        sendPaymentButton = findViewById(R.id.sendPaymentButton)
        paymentResultCard = findViewById(R.id.paymentResultCard)
        paymentResultStatusText = findViewById(R.id.paymentResultStatusText)
        paymentResultFeeText = findViewById(R.id.paymentResultFeeText)
        paymentResultHashText = findViewById(R.id.paymentResultHashText)
        paymentResultErrorText = findViewById(R.id.paymentResultErrorText)
        listPaymentsButton = findViewById(R.id.listPaymentsButton)
        paymentsListContainer = findViewById(R.id.paymentsListContainer)

        cardChannels = findViewById(R.id.cardChannels)
        listChannelsButton = findViewById(R.id.listChannelsButton)
        openChannelAmountInput = findViewById(R.id.openChannelAmountInput)
        openChannelPreset250 = findViewById(R.id.openChannelPreset250)
        openChannelPreset500 = findViewById(R.id.openChannelPreset500)
        openChannelPreset1000 = findViewById(R.id.openChannelPreset1000)
        openChannelPreviewText = findViewById(R.id.openChannelPreviewText)
        openChannelButton = findViewById(R.id.openChannelButton)
        openChannelStatusText = findViewById(R.id.openChannelStatusText)
        channelsListContainer = findViewById(R.id.channelsListContainer)

        cardLogs = findViewById(R.id.cardLogs)
        logsHeaderRow = findViewById(R.id.logsHeaderRow)
        copyLogButton = findViewById(R.id.copyLogButton)
        clearLogButton = findViewById(R.id.clearLogButton)
        logsChevron = findViewById(R.id.logsChevron)
        latestLogPreviewText = findViewById(R.id.latestLogPreviewText)
        logScrollView = findViewById(R.id.logScrollView)
        logView = findViewById(R.id.logView)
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
            R.id.navLogs to cardLogs,
        )
        for ((buttonId, targetView) in jumps) {
            findViewById<View>(buttonId).setOnClickListener {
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
            ) { FiberRuntime.newInvoice(amount, description, null) }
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
        scanInvoiceButton.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                launchQrScanner()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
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
            val invoice = payInvoiceInput.text?.toString()?.trim().orEmpty()
            if (invoice.isEmpty()) {
                toast("Scan or paste an invoice first")
                return@setOnClickListener
            }
            sendPaymentForInvoice(invoice)
        }
        listPaymentsButton.setOnClickListener { refreshPayments() }

        // Channels
        listChannelsButton.setOnClickListener { refreshChannels() }
        val presets = listOf(
            openChannelPreset250 to "250",
            openChannelPreset500 to "500",
            openChannelPreset1000 to "1000",
        )
        for ((button, value) in presets) {
            button.setOnClickListener {
                openChannelAmountInput.setText(value)
                openChannelAmountInput.setSelection(value.length)
            }
        }
        openChannelAmountInput.doAfterTextChanged {
            updateOpenChannelPreview()
        }
        openChannelButton.setOnClickListener {
            onOpenChannelClicked()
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

    private fun launchQrScanner() {
        qrScanLauncher.launch(Intent(this, QrScannerActivity::class.java))
    }

    private fun sendPaymentForInvoice(invoice: String) {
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
            FiberRuntime.sendPayment(invoice, null, null, null, null, false)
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
        val canEditOpenChannel = snapshot.running && !isOpeningChannel
        openChannelButton.isEnabled = canEditOpenChannel
        openChannelAmountInput.isEnabled = canEditOpenChannel
        openChannelPreset250.isEnabled = canEditOpenChannel
        openChannelPreset500.isEnabled = canEditOpenChannel
        openChannelPreset1000.isEnabled = canEditOpenChannel
        sendPaymentButton.isEnabled = snapshot.running
        listPaymentsButton.isEnabled = snapshot.running

        if (snapshot.running && !wasRunning) {
            refreshAllNodeData()
        } else if (!snapshot.running && wasRunning) {
            currentNodePubkey = null
            lastBalance = null
            isOpeningChannel = false
            openChannelButton.text = "Open Channel"
            openChannelStatusText.visibility = View.GONE
            openChannelStatusText.text = ""
            updateOpenChannelPreview()
            jitFirstReceiveHint.text = FIRST_JIT_RECEIVE_HINT
            renderChannelsEmpty("Start node to inspect channels")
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
            lastBalance = b
            metricBalanceValue.text = b.capacityCkb
            updateOpenChannelPreview()
        }, onError = {
            metricBalanceValue.text = "Syncing…"
        }) { FiberRuntime.ckbBalance() }
    }

    private fun updateOpenChannelPreview() {
        val raw = openChannelAmountInput.text?.toString().orEmpty()
        val validation = FiberRuntime.parseChannelFundingPlan(raw)
        val plan = validation.plan
        if (plan == null) {
            openChannelPreviewText.text = validation.error ?: "Enter a CKB amount > ${FiberRuntime.CHANNEL_RESERVE_CKB}."
            openChannelPreviewText.setTextColor(ContextCompat.getColor(this, R.color.text_tertiary))
            return
        }
        val balance = lastBalance
        val onChainPart = if (balance != null) {
            "On-chain: ${balance.capacityCkb}"
        } else {
            "On-chain: —"
        }
        val base = "Spendable to send: ~${plan.spendableCkbDisplay} · ${plan.reserveCkbDisplay} refundable reserve · $onChainPart"
        if (balance != null && balance.ready && balance.capacityShannons < plan.fundingShannons) {
            openChannelPreviewText.text = "$base\nNot enough on-chain CKB — fund your Wallet address first."
            openChannelPreviewText.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
        } else {
            openChannelPreviewText.text = base
            openChannelPreviewText.setTextColor(ContextCompat.getColor(this, R.color.text_tertiary))
        }
    }

    private fun showOpenChannelStatus(message: String, colorRes: Int) {
        openChannelStatusText.visibility = View.VISIBLE
        openChannelStatusText.setTextColor(ContextCompat.getColor(this, colorRes))
        openChannelStatusText.text = message
    }

    private fun onOpenChannelClicked() {
        val rawAmount = openChannelAmountInput.text?.toString()?.trim().orEmpty()
        val validation = FiberRuntime.parseChannelFundingPlan(rawAmount)
        val plan = validation.plan
        if (plan == null) {
            val err = validation.error ?: "Invalid funding amount"
            showOpenChannelStatus(err, R.color.status_err)
            toast(err)
            return
        }

        val balance = lastBalance
        if (balance != null && balance.ready && balance.capacityShannons < plan.fundingShannons) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Insufficient on-chain CKB")
                .setMessage(
                    "Need ${plan.fundingCkbDisplay} (plus a small on-chain fee), but your Wallet has ${balance.capacityCkb} available.",
                )
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Go to Wallet") { _, _ ->
                    mainScrollView.post {
                        mainScrollView.smoothScrollTo(0, cardWallet.top)
                    }
                }
                .show()
            return
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Open channel to Studio LSP?")
            .setMessage(
                "Total funding: ${plan.fundingCkbDisplay}\n" +
                    "Spendable to send: ~${plan.spendableCkbDisplay}\n" +
                    "Refundable reserve: ${plan.reserveCkbDisplay}\n" +
                    "Peer: Studio Testnet LSP\n" +
                    "Type: Private · Bidirectional",
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open Channel") { _, _ ->
                executeOpenStudioLspChannel(rawAmount)
            }
            .show()
    }

    private fun executeOpenStudioLspChannel(rawAmount: String) {
        isOpeningChannel = true
        openChannelButton.text = "Opening channel…"
        openChannelStatusText.visibility = View.GONE
        openChannelStatusText.text = ""
        renderState(FiberRuntime.currentState())

        runRpc(
            "openStudioLspChannel",
            onSuccess = { tempId ->
                isOpeningChannel = false
                openChannelButton.text = "Open Channel"
                renderState(FiberRuntime.currentState())
                val trimmedId = tempId.trim()
                val shortId = FiberFormatters.truncateMiddle(trimmedId, 12, 8)
                showOpenChannelStatus(
                    "Channel opening requested (temp ID $shortId). Wait ~1–2 blocks for confirmation.",
                    R.color.status_ok,
                )
                refreshChannels()
                refreshBalance()
            },
            onError = { err ->
                isOpeningChannel = false
                openChannelButton.text = "Open Channel"
                renderState(FiberRuntime.currentState())
                showOpenChannelStatus(err, R.color.status_err)
                toast(err)
            },
        ) {
            FiberRuntime.openStudioLspChannel(rawAmount)
        }
    }

    private fun refreshChannels() {
        runRpc("listChannels", onSuccess = { payload ->
            val channels = FiberFormatters.parseChannels(payload)
            renderChannels(channels)
        }) { FiberRuntime.listChannels(includeClosed = false) }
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
            jitFirstReceiveHint.text = FIRST_JIT_RECEIVE_HINT
            renderChannelsEmpty(
                "No channels yet. Open a channel above to send CKB, or create and share an invoice in Receive to open a 0-CKB JIT channel via Studio Testnet LSP.",
            )
            return
        }
        jitFirstReceiveHint.text = CHANNEL_READY_RECEIVE_HINT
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
        private const val FIRST_JIT_RECEIVE_HINT =
            "First JIT receive (0 CKB): min 120 CKB (100 CKB refundable channel reserve + 10 CKB open fee). Works from any official Fiber v0.11+ wallet."
        private const val CHANNEL_READY_RECEIVE_HINT =
            "Channel ready — receive any amount up to your inbound capacity."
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
