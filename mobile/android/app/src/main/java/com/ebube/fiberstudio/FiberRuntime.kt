package com.ebube.fiberstudio

import android.content.Context
import android.system.Os
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

object FiberRuntime {
    private const val CONFIG_ASSET = "fiber_config.yml"
    private const val CONFIG_FILE = "fiber_config.yml"
    private const val DATA_DIR_NAME = "fiber-data"
    private const val CKB_DIR_NAME = "ckb"
    private const val CKB_KEY_FILE = "key"
    private const val NATIVE_LOG_FILE = "fiber_ffi.log"
    private const val LOG_LEVEL = "info"
    private const val DEFAULT_TRAMPOLINE_HOPS_JSON =
        "[\"${RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY}\"]"

    const val CHANNEL_RESERVE_CKB = 100L
    val CHANNEL_RESERVE_SHANNONS: BigInteger = BigInteger.valueOf(10_000_000_000L)
    private val MAX_U64_BIG_INT = BigInteger("FFFFFFFFFFFFFFFF", 16)
    private val SECP256K1_ORDER =
        BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val SHANNONS_PER_CKB = BigDecimal("100000000")
    private val SECURE_RANDOM = SecureRandom()

    data class ChannelFundingPlan(
        val fundingShannons: BigInteger,
        val fundingShannonsHex: String,
        val fundingCkbDisplay: String,
        val spendableShannons: BigInteger,
        val spendableCkbDisplay: String,
        val reserveCkbDisplay: String = "$CHANNEL_RESERVE_CKB CKB",
    )

    data class ChannelFundingValidation(
        val plan: ChannelFundingPlan? = null,
        val error: String? = null,
    )

    data class NativeResult(
        val success: Boolean,
        val value: String?,
        val error: String?,
    ) {
        companion object {
            fun ok(value: String): NativeResult = NativeResult(true, value, null)
            fun error(error: String): NativeResult = NativeResult(false, null, error)

            fun fromPrefixed(raw: String?): NativeResult {
                if (raw == null) {
                    return error("Empty native response")
                }
                if (raw.startsWith("OK\n")) {
                    return ok(raw.substring(3))
                }
                if (raw.startsWith("ERROR\n")) {
                    return error(raw.substring(6))
                }
                return error(raw)
            }
        }
    }

    data class StateSnapshot(
        val preparing: Boolean,
        val cancelling: Boolean,
        val prepareStatus: String,
        val ckbReady: Boolean,
        val running: Boolean,
    )

    fun interface StateListener {
        fun onStateChanged(snapshot: StateSnapshot)
    }

    private val stateLock = Any()
    private val stateListeners = CopyOnWriteArrayList<StateListener>()

    private var preparing = false
    private var cancelling = false
    private var prepareStatus = "idle"
    private var ckbReady = false
    private var running = false

    init {
        FiberNative.addCkbPrepareListener { status, resultJson ->
            handleCkbPrepareUpdate(status, resultJson)
        }
    }

    fun addStateListener(listener: StateListener) {
        stateListeners.add(listener)
        listener.onStateChanged(currentState())
    }

    fun removeStateListener(listener: StateListener) {
        stateListeners.remove(listener)
    }

    fun currentState(): StateSnapshot = synchronized(stateLock) {
        snapshotLocked()
    }

    private fun snapshotLocked(): StateSnapshot = StateSnapshot(
        preparing = preparing,
        cancelling = cancelling,
        prepareStatus = prepareStatus,
        ckbReady = ckbReady,
        running = running,
    )

    fun version(): String {
        val error = FiberNative.ensureLoaded()
        if (error != null) {
            return error
        }
        return FiberNative.nativeVersion()
    }

    fun hasCkbKey(context: Context): Boolean {
        val file = getCkbKeyFile(context.applicationContext)
        return file.exists() && file.length() > 0L
    }

    fun saveCkbPrivateKey(context: Context, privateKeyHex: String): NativeResult {
        val normalized = try {
            normalizePrivateKey(privateKeyHex)
        } catch (err: IOException) {
            return NativeResult.error(err.message ?: "invalid private key")
        }
        return writeCkbPrivateKey(context.applicationContext, normalized)
    }

    fun generateCkbPrivateKey(context: Context): NativeResult {
        val normalized = randomSecretKeyHex()
        return writeCkbPrivateKey(context.applicationContext, normalized)
    }

    fun deriveFundingAddress(context: Context): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }
        val appContext = context.applicationContext
        if (!hasCkbKey(appContext)) {
            return NativeResult.error("CKB private key is not set")
        }
        return try {
            ensureNativeLogFileEnv(appContext)
            val configFile = ensureConfigFile(appContext)
            val dataDir = ensureDataDir(appContext)
            NativeResult.fromPrefixed(
                FiberNative.nativeFundingAddress(configFile.absolutePath, dataDir.absolutePath),
            )
        } catch (err: IOException) {
            NativeResult.error(err.message ?: "failed to prepare config")
        }
    }

    fun prepareCkb(context: Context): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }

        val appContext = context.applicationContext
        if (!hasCkbKey(appContext)) {
            return NativeResult.error("CKB funding key is not set; paste or generate one first")
        }

        val startSnapshot = synchronized(stateLock) {
            if (running) {
                return NativeResult.error("Fiber is already running")
            }
            if (preparing) {
                return NativeResult.error("CKB preparation is already in progress")
            }
            if (cancelling) {
                return NativeResult.error("CKB preparation cancellation is in progress")
            }
            preparing = true
            ckbReady = false
            prepareStatus = "requested"
            snapshotLocked()
        }
        notifyStateChanged(startSnapshot)

        return try {
            ensureNativeLogFileEnv(appContext)
            val configFile = ensureConfigFile(appContext)
            val dataDir = ensureDataDir(appContext)

            val result = NativeResult.fromPrefixed(
                FiberNative.nativePrepareCkb(
                    configFile.absolutePath,
                    dataDir.absolutePath,
                    LOG_LEVEL,
                ),
            )
            if (!result.success) {
                val failSnapshot = synchronized(stateLock) {
                    preparing = false
                    prepareStatus = "failed"
                    snapshotLocked()
                }
                notifyStateChanged(failSnapshot)
            }
            result
        } catch (err: IOException) {
            val failSnapshot = synchronized(stateLock) {
                preparing = false
                prepareStatus = "failed"
                snapshotLocked()
            }
            notifyStateChanged(failSnapshot)
            NativeResult.error("prepareCkb failed: ${err.message}")
        }
    }

    fun cancelPrepareCkb(): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }

        val cancelStartSnapshot = synchronized(stateLock) {
            if (cancelling) {
                return NativeResult.error("CKB preparation cancellation is already in progress")
            }
            cancelling = true
            snapshotLocked()
        }
        notifyStateChanged(cancelStartSnapshot)

        var result: NativeResult? = null
        return try {
            NativeResult.fromPrefixed(FiberNative.nativeCancelPrepareCkb()).also {
                result = it
            }
        } finally {
            val finalSnapshot = synchronized(stateLock) {
                cancelling = false
                if (result?.success == true) {
                    preparing = false
                    ckbReady = false
                    prepareStatus = "cancelled"
                }
                snapshotLocked()
            }
            notifyStateChanged(finalSnapshot)
        }
    }

    fun start(context: Context): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }

        val appContext = context.applicationContext
        if (!hasCkbKey(appContext)) {
            return NativeResult.error("CKB funding key is not set; paste or generate one first")
        }

        synchronized(stateLock) {
            if (running) {
                return NativeResult.ok("Fiber already running")
            }
            if (preparing || cancelling) {
                return NativeResult.error("CKB preparation is still in progress")
            }
        }

        return try {
            ensureNativeLogFileEnv(appContext)
            val configFile = ensureConfigFile(appContext)
            val dataDir = ensureDataDir(appContext)
            val result = NativeResult.fromPrefixed(
                FiberNative.nativeStart(
                    configFile.absolutePath,
                    dataDir.absolutePath,
                    LOG_LEVEL,
                ),
            )
            if (result.success) {
                val startedSnapshot = synchronized(stateLock) {
                    running = true
                    preparing = false
                    cancelling = false
                    snapshotLocked()
                }
                notifyStateChanged(startedSnapshot)
            }
            result
        } catch (err: IOException) {
            NativeResult.error("start failed: ${err.message}")
        }
    }

    fun stop(): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }
        val result = NativeResult.fromPrefixed(FiberNative.nativeStop())
        val stoppedSnapshot = synchronized(stateLock) {
            running = false
            preparing = false
            cancelling = false
            snapshotLocked()
        }
        notifyStateChanged(stoppedSnapshot)
        return result
    }

    fun syncConfigFile(context: Context): NativeResult = try {
        val configFile = ensureConfigFile(context.applicationContext)
        NativeResult.ok("Updated ${configFile.name}")
    } catch (err: IOException) {
        NativeResult.error(err.message ?: "failed to write config")
    }

    fun nodeInfo(): NativeResult = callRunning { FiberNative.nativeNodeInfo() }

    fun ckbReadiness(): NativeResult = callRunning { FiberNative.nativeCkbReadiness() }

    fun ckbBalance(): NativeResult = callRunning { FiberNative.nativeCkbBalance() }

    fun listChannels(includeClosed: Boolean = false): NativeResult =
        callRunning { FiberNative.nativeListChannels(includeClosed) }

    fun parseChannelFundingPlan(amountCkb: String): ChannelFundingValidation {
        val shannons = try {
            ckbDecimalToShannons(amountCkb)
        } catch (err: IllegalArgumentException) {
            return ChannelFundingValidation(error = err.message ?: "invalid CKB amount")
        }
        if (shannons <= CHANNEL_RESERVE_SHANNONS) {
            return ChannelFundingValidation(
                error = "Funding amount must be greater than $CHANNEL_RESERVE_CKB CKB ($CHANNEL_RESERVE_CKB CKB is locked as refundable channel reserve).",
            )
        }
        if (shannons >= MAX_U64_BIG_INT) {
            return ChannelFundingValidation(error = "Funding amount is too large.")
        }
        val spendable = shannons.subtract(CHANNEL_RESERVE_SHANNONS)
        return ChannelFundingValidation(
            plan = ChannelFundingPlan(
                fundingShannons = shannons,
                fundingShannonsHex = "0x${shannons.toString(16)}",
                fundingCkbDisplay = FiberFormatters.shannonsToCkbString(shannons),
                spendableShannons = spendable,
                spendableCkbDisplay = FiberFormatters.shannonsToCkbString(spendable),
            ),
        )
    }

    fun openChannel(
        pubkey: String,
        amountCkb: String,
        isPublic: Boolean = false,
        oneWay: Boolean = false,
    ): NativeResult {
        val trimmedPubkey = pubkey.trim()
        if (trimmedPubkey.isEmpty()) {
            return NativeResult.error("peer pubkey is required")
        }
        val amountHex = try {
            ckbDecimalToShannonsHex(amountCkb)
        } catch (err: IllegalArgumentException) {
            return NativeResult.error(err.message ?: "invalid CKB amount")
        }
        return callRunning {
            FiberNative.nativeOpenChannel(trimmedPubkey, amountHex, isPublic, oneWay)
        }
    }

    internal fun isOpenChannelInitRetryable(rawError: String?): Boolean {
        val lower = rawError?.lowercase(Locale.US).orEmpty()
        return lower.contains("feature not found") ||
            lower.contains("waiting for peer to send init") ||
            lower.contains("init message")
    }

    fun openStudioLspChannel(amountCkb: String): NativeResult {
        val validation = parseChannelFundingPlan(amountCkb)
        if (validation.plan == null) {
            return NativeResult.error(validation.error ?: "invalid funding amount")
        }
        val lspPubkey = RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY
        val peersResult = listPeers()
        val alreadyConnected = peersResult.success &&
            FiberFormatters.parsePeers(peersResult.value.orEmpty())
                .any { it.pubkey.equals(lspPubkey, ignoreCase = true) }
        if (!alreadyConnected) {
            val connectResult = connectPeer(
                RuntimeConfigStore.STUDIO_LSP_TESTNET_MULTIADDR,
                save = true,
            )
            if (!connectResult.success) {
                return connectResult
            }
            var connected = false
            repeat(6) {
                Thread.sleep(500L)
                val poll = listPeers()
                if (poll.success &&
                    FiberFormatters.parsePeers(poll.value.orEmpty())
                        .any { it.pubkey.equals(lspPubkey, ignoreCase = true) }
                ) {
                    connected = true
                    return@repeat
                }
            }
            if (!connected) {
                // Proceed anyway; openChannel will return the precise peer/Init error if still disconnected.
            }
        }
        val initial = openChannel(
            pubkey = lspPubkey,
            amountCkb = amountCkb,
            isPublic = false,
            oneWay = false,
        )
        if (!initial.success && isOpenChannelInitRetryable(initial.error)) {
            Thread.sleep(1500L)
            return openChannel(
                pubkey = lspPubkey,
                amountCkb = amountCkb,
                isPublic = false,
                oneWay = false,
            )
        }
        return initial
    }

    fun newInvoice(
        amountCkb: String,
        description: String?,
        allowTrampolineRouting: Boolean? = null,
    ): NativeResult {
        val amountHex = try {
            ckbDecimalToShannonsHex(amountCkb)
        } catch (err: IllegalArgumentException) {
            return NativeResult.error(err.message ?: "invalid CKB amount")
        }
        val allowTrampolineMode = when (allowTrampolineRouting) {
            null -> -1
            false -> 0
            true -> 1
        }
        return callRunning {
            FiberNative.nativeNewInvoice(
                amountHex,
                description?.trim()?.takeIf { it.isNotEmpty() },
                allowTrampolineMode,
            )
        }
    }

    fun connectPeer(address: String, save: Boolean = true): NativeResult {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) {
            return NativeResult.error("peer multiaddr is required")
        }
        return callRunning {
            FiberNative.nativeConnectPeer(trimmed, save)
        }
    }

    fun listPeers(): NativeResult = callRunning { FiberNative.nativeListPeers() }

    fun sendPayment(
        invoice: String?,
        targetPubkey: String?,
        amountCkb: String?,
        maxFeeCkb: String?,
        trampolineHopsJson: String?,
        dryRun: Boolean = false,
    ): NativeResult {
        val amountHex = try {
            optionalCkbDecimalToShannonsHex(amountCkb)
        } catch (err: IllegalArgumentException) {
            return NativeResult.error(err.message ?: "invalid CKB amount")
        }
        val maxFeeHex = try {
            optionalCkbDecimalToShannonsHex(maxFeeCkb)
        } catch (err: IllegalArgumentException) {
            return NativeResult.error(err.message ?: "invalid max fee CKB amount")
        }
        val normalizedInvoice = invoice?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedTarget = targetPubkey?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedTrampoline = trampolineHopsJson?.trim()?.takeIf { it.isNotEmpty() }
        val initial = callRunning {
            FiberNative.nativeSendPayment(
                normalizedInvoice,
                normalizedTarget,
                amountHex,
                maxFeeHex,
                normalizedTrampoline,
                dryRun,
            )
        }
        if (!shouldFallbackToDefaultTrampoline(initial, normalizedTrampoline, dryRun)) {
            return initial
        }
        val retry = callRunning {
            FiberNative.nativeSendPayment(
                normalizedInvoice,
                normalizedTarget,
                amountHex,
                maxFeeHex,
                DEFAULT_TRAMPOLINE_HOPS_JSON,
                dryRun,
            )
        }
        return if (isFallbackTargetMismatch(retry)) initial else retry
    }

    internal fun shouldFallbackToDefaultTrampoline(
        result: NativeResult,
        explicitTrampolineHopsJson: String?,
        dryRun: Boolean,
    ): Boolean {
        if (!explicitTrampolineHopsJson.isNullOrBlank() || dryRun) {
            return false
        }
        if (!result.success) {
            return isNoPathError(result.error)
        }
        val summary = FiberFormatters.parsePayment(result.value.orEmpty()) ?: return false
        return summary.status.equals("Failed", ignoreCase = true) &&
            isNoPathError(summary.failedError)
    }

    internal fun isFallbackTargetMismatch(result: NativeResult): Boolean {
        if (result.success) {
            return false
        }
        val lower = result.error?.lowercase(Locale.US).orEmpty()
        return lower.contains("must not contain target_pubkey") ||
            lower.contains("first hop must not be")
    }

    private fun isNoPathError(rawError: String?): Boolean {
        val lower = rawError?.lowercase(Locale.US).orEmpty()
        if (lower.isEmpty()) {
            return false
        }
        val excluded = lower.contains("insufficient") ||
            lower.contains("balance") ||
            lower.contains("max_fee") ||
            lower.contains("open fee")
        if (excluded) {
            return false
        }
        return lower.contains("nopathfound") ||
            lower.contains("no path") ||
            lower.contains("failed to build route")
    }

    fun buildRouter(hopsInfoJson: String, amountCkb: String?): NativeResult {
        val trimmedHops = hopsInfoJson.trim()
        if (trimmedHops.isEmpty()) {
            return NativeResult.error("hops_info JSON is required")
        }
        val amountHex = try {
            optionalCkbDecimalToShannonsHex(amountCkb)
        } catch (err: IllegalArgumentException) {
            return NativeResult.error(err.message ?: "invalid CKB amount")
        }
        return callRunning {
            FiberNative.nativeBuildRouter(trimmedHops, amountHex)
        }
    }

    fun sendPaymentWithRouter(
        routerJson: String,
        invoice: String?,
        paymentHash: String?,
        dryRun: Boolean = false,
    ): NativeResult {
        val trimmedRouter = routerJson.trim()
        if (trimmedRouter.isEmpty()) {
            return NativeResult.error("router JSON is required")
        }
        return callRunning {
            FiberNative.nativeSendPaymentWithRouter(
                trimmedRouter,
                invoice?.trim()?.takeIf { it.isNotEmpty() },
                paymentHash?.trim()?.takeIf { it.isNotEmpty() },
                dryRun,
            )
        }
    }

    fun getPayment(paymentHash: String): NativeResult {
        val trimmed = paymentHash.trim()
        if (trimmed.isEmpty()) {
            return NativeResult.error("payment_hash is required")
        }
        return callRunning {
            FiberNative.nativeGetPayment(trimmed)
        }
    }

    fun listPayments(limit: Long = 20L): NativeResult =
        callRunning { FiberNative.nativeListPayments(limit) }

    private inline fun callRunning(block: () -> String): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }
        val result = NativeResult.fromPrefixed(block())
        if (!result.success && result.error?.contains("node is not running") == true) {
            val stoppedSnapshot = synchronized(stateLock) {
                running = false
                snapshotLocked()
            }
            notifyStateChanged(stoppedSnapshot)
        }
        return result
    }

    private fun handleCkbPrepareUpdate(status: Int, resultJson: String) {
        val parsedStatus = try {
            JSONObject(resultJson).optString("status", "")
        } catch (_: JSONException) {
            ""
        }

        val snapshot = synchronized(stateLock) {
            if (parsedStatus.isNotEmpty()) {
                prepareStatus = parsedStatus
            }

            when (parsedStatus) {
                "ready" -> {
                    preparing = false
                    ckbReady = true
                }
                "failed" -> {
                    preparing = false
                    ckbReady = false
                }
                "" -> {
                    if (status == 0) {
                        preparing = false
                        ckbReady = true
                        prepareStatus = "ready"
                    } else {
                        preparing = false
                        ckbReady = false
                        prepareStatus = "failed"
                    }
                }
                else -> {
                    if (!cancelling) {
                        preparing = true
                    }
                    ckbReady = false
                }
            }
            snapshotLocked()
        }
        notifyStateChanged(snapshot)
    }

    private fun notifyStateChanged(snapshot: StateSnapshot) {
        for (listener in stateListeners) {
            listener.onStateChanged(snapshot)
        }
    }

    private fun writeCkbPrivateKey(context: Context, normalizedKey: String): NativeResult {
        val keyFile = getCkbKeyFile(context)
        val ckbDir = keyFile.parentFile
        if (ckbDir == null || (!ckbDir.exists() && !ckbDir.mkdirs())) {
            return NativeResult.error("cannot create ckb directory")
        }
        try {
            FileOutputStream(keyFile).use { output ->
                output.write((normalizedKey + "\n").toByteArray(StandardCharsets.US_ASCII))
            }
        } catch (err: IOException) {
            return NativeResult.error("cannot write key file: ${err.message}")
        }

        val snapshot = synchronized(stateLock) {
            ckbReady = false
            if (!preparing && !running && !cancelling) {
                prepareStatus = "idle"
            }
            snapshotLocked()
        }
        notifyStateChanged(snapshot)
        return deriveFundingAddress(context)
    }

    @Throws(IOException::class)
    private fun ensureNativeLogFileEnv(context: Context) {
        val logFile = File(context.applicationContext.filesDir, NATIVE_LOG_FILE)
        runCatching {
            Os.setenv("FIBER_FFI_LOG_FILE", logFile.absolutePath, false)
        }
    }

    private fun ensureConfigFile(context: Context): File {
        val configFile = File(context.filesDir, CONFIG_FILE)
        val baseYaml = context.assets.open(CONFIG_ASSET).bufferedReader(StandardCharsets.UTF_8).use {
            it.readText()
        }
        // Always apply the bundled defaults cleanly so upgrading testers cannot remain stuck
        // with stale overrides (e.g. disabled JIT) left over from earlier POC builds.
        val mergedYaml = RuntimeConfigStore.applyOverridesToYaml(
            baseYaml,
            RuntimeConfigStore.RuntimeConfigOverrides(),
        )
        FileOutputStream(configFile).use { output ->
            output.write(mergedYaml.toByteArray(StandardCharsets.UTF_8))
        }
        return configFile
    }

    @Throws(IOException::class)
    private fun ensureDataDir(context: Context): File {
        val dataDir = File(context.filesDir, DATA_DIR_NAME)
        if (!dataDir.exists() && !dataDir.mkdirs()) {
            throw IOException("cannot create ${dataDir.absolutePath}")
        }
        return dataDir
    }

    private fun getCkbKeyFile(context: Context): File =
        File(File(File(context.filesDir, DATA_DIR_NAME), CKB_DIR_NAME), CKB_KEY_FILE)

    private fun randomSecretKeyHex(): String {
        val key = ByteArray(32)
        var value: BigInteger
        do {
            SECURE_RANDOM.nextBytes(key)
            value = BigInteger(1, key)
        } while (value.signum() == 0 || value >= SECP256K1_ORDER)
        return key.joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }
    }

    @Throws(IOException::class)
    private fun normalizePrivateKey(privateKeyHex: String): String {
        var value = privateKeyHex.trim()
        if (value.startsWith("0x") || value.startsWith("0X")) {
            value = value.substring(2)
        }
        if (value.length != 64) {
            throw IOException("private key must be 32 bytes (64 hex chars)")
        }
        for (ch in value) {
            val isHex = (ch in '0'..'9') || (ch in 'a'..'f') || (ch in 'A'..'F')
            if (!isHex) {
                throw IOException("private key must contain only hex characters")
            }
        }
        val numeric = BigInteger(value, 16)
        if (numeric.signum() == 0 || numeric >= SECP256K1_ORDER) {
            throw IOException("private key is outside secp256k1 range")
        }
        return value.lowercase(Locale.US)
    }

    private fun optionalCkbDecimalToShannonsHex(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return null
        }
        return ckbDecimalToShannonsHex(trimmed)
    }

    private fun ckbDecimalToShannonsHex(amountCkb: String): String =
        "0x${ckbDecimalToShannons(amountCkb).toString(16)}"

    private fun ckbDecimalToShannons(amountCkb: String): BigInteger {
        val trimmed = amountCkb.trim()
        require(trimmed.isNotEmpty()) { "amount is empty" }
        val decimal = try {
            BigDecimal(trimmed)
        } catch (_: NumberFormatException) {
            throw IllegalArgumentException("invalid CKB amount: $trimmed")
        }
        val shannons = try {
            decimal.multiply(SHANNONS_PER_CKB).toBigIntegerExact()
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("CKB amount supports at most 8 decimal places")
        }
        require(shannons > BigInteger.ZERO) { "amount must be greater than 0" }
        return shannons
    }
}
