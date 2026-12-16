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
        val prepareStatus: String,
        val ckbReady: Boolean,
        val running: Boolean,
    )

    fun interface StateListener {
        fun onStateChanged(snapshot: StateSnapshot)
    }

    private val stateListeners = CopyOnWriteArrayList<StateListener>()

    @Volatile
    private var preparing = false

    @Volatile
    private var prepareStatus = "idle"

    @Volatile
    private var ckbReady = false

    @Volatile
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

    fun currentState(): StateSnapshot = StateSnapshot(
        preparing = preparing,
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

    @Synchronized
    fun prepareCkb(context: Context): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }
        if (running) {
            return NativeResult.error("Fiber is already running")
        }
        if (preparing) {
            return NativeResult.error("CKB preparation is already in progress")
        }

        val appContext = context.applicationContext
        if (!hasCkbKey(appContext)) {
            return NativeResult.error("CKB funding key is not set; paste or generate one first")
        }

        return try {
            val configFile = ensureConfigFile(appContext)
            val dataDir = ensureDataDir(appContext)

            preparing = true
            ckbReady = false
            prepareStatus = "requested"
            notifyStateChanged()

            val result = NativeResult.fromPrefixed(
                FiberNative.nativePrepareCkb(
                    configFile.absolutePath,
                    dataDir.absolutePath,
                    LOG_LEVEL,
                ),
            )
            if (!result.success) {
                preparing = false
                prepareStatus = "failed"
                notifyStateChanged()
            }
            result
        } catch (err: IOException) {
            preparing = false
            prepareStatus = "failed"
            notifyStateChanged()
            NativeResult.error("prepareCkb failed: ${err.message}")
        }
    }

    @Synchronized
    fun cancelPrepareCkb(): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }
        val result = NativeResult.fromPrefixed(FiberNative.nativeCancelPrepareCkb())
        if (result.success) {
            preparing = false
            ckbReady = false
            prepareStatus = "cancelled"
            notifyStateChanged()
        }
        return result
    }

    @Synchronized
    fun start(context: Context): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }
        if (running) {
            return NativeResult.ok("Fiber already running")
        }
        val appContext = context.applicationContext
        if (!hasCkbKey(appContext)) {
            return NativeResult.error("CKB funding key is not set; paste or generate one first")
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
                running = true
                preparing = false
                notifyStateChanged()
            }
            result
        } catch (err: IOException) {
            NativeResult.error("start failed: ${err.message}")
        }
    }

    @Synchronized
    fun stop(): NativeResult {
        val loadError = FiberNative.ensureLoaded()
        if (loadError != null) {
            return NativeResult.error(loadError)
        }
        val result = NativeResult.fromPrefixed(FiberNative.nativeStop())
        running = false
        notifyStateChanged()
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
            running = false
            notifyStateChanged()
        }
        return result
    }

    @Synchronized
    private fun handleCkbPrepareUpdate(status: Int, resultJson: String) {
        val parsedStatus = try {
            JSONObject(resultJson).optString("status", "")
        } catch (_: JSONException) {
            ""
        }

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
                preparing = true
                ckbReady = false
            }
        }
        notifyStateChanged()
    }

    private fun notifyStateChanged() {
        val snapshot = currentState()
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

        synchronized(this) {
            ckbReady = false
            if (!preparing && !running) {
                prepareStatus = "idle"
            }
            notifyStateChanged()
        }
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
