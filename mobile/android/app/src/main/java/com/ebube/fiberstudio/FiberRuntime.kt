package com.ebube.fiberstudio

import android.content.Context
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
    private const val LOG_LEVEL = "info"

    private val SECP256K1_ORDER =
        BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val SHANNONS_PER_CKB = BigDecimal("100000000")
    private val SECURE_RANDOM = SecureRandom()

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

    fun nodeInfo(): NativeResult = callRunning { FiberNative.nativeNodeInfo() }

    fun ckbReadiness(): NativeResult = callRunning { FiberNative.nativeCkbReadiness() }

    fun ckbBalance(): NativeResult = callRunning { FiberNative.nativeCkbBalance() }

    fun listChannels(): NativeResult = callRunning { FiberNative.nativeListChannels() }

    fun newInvoice(amountCkb: String, description: String?): NativeResult {
        val amountHex = try {
            ckbDecimalToShannonsHex(amountCkb)
        } catch (err: IllegalArgumentException) {
            return NativeResult.error(err.message ?: "invalid CKB amount")
        }
        return callRunning {
            FiberNative.nativeNewInvoice(amountHex, description?.trim()?.takeIf { it.isNotEmpty() })
        }
    }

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
    private fun ensureConfigFile(context: Context): File {
        val configFile = File(context.filesDir, CONFIG_FILE)
        context.assets.open(CONFIG_ASSET).use { input ->
            FileOutputStream(configFile).use { output ->
                input.copyTo(output)
            }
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

    private fun ckbDecimalToShannonsHex(amountCkb: String): String {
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
        return "0x${shannons.toString(16)}"
    }
}
