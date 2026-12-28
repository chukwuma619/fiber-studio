package com.ebube.fiberstudio

import java.util.concurrent.CopyOnWriteArrayList

object FiberNative {
    fun interface CkbPrepareListener {
        fun onCkbPrepareUpdate(status: Int, resultJson: String)
    }

    fun interface NativeEventListener {
        fun onNativeEvent(eventJson: String)
    }

    private val prepareListeners = CopyOnWriteArrayList<CkbPrepareListener>()
    private val eventListeners = CopyOnWriteArrayList<NativeEventListener>()

    private var loaded = false
    private var loadError: String? = null

    @Synchronized
    fun ensureLoaded(): String? {
        if (loaded) {
            return null
        }
        loadError?.let { return it }

        return try {
            System.loadLibrary("fiber_ffi")
            System.loadLibrary("fiber_bridge")
            loaded = true
            null
        } catch (error: LinkageError) {
            val message = "Failed to load native libraries: ${error.message}"
            loadError = message
            message
        }
    }

    fun addCkbPrepareListener(listener: CkbPrepareListener) {
        prepareListeners.add(listener)
    }

    fun removeCkbPrepareListener(listener: CkbPrepareListener) {
        prepareListeners.remove(listener)
    }

    fun addNativeEventListener(listener: NativeEventListener) {
        eventListeners.add(listener)
    }

    fun removeNativeEventListener(listener: NativeEventListener) {
        eventListeners.remove(listener)
    }

    @JvmStatic
    fun onCkbPrepareUpdate(status: Int, resultJson: String) {
        for (listener in prepareListeners) {
            listener.onCkbPrepareUpdate(status, resultJson)
        }
    }

    @JvmStatic
    fun onNativeEvent(eventJson: String) {
        for (listener in eventListeners) {
            listener.onNativeEvent(eventJson)
        }
    }

    @JvmStatic
    external fun nativeVersion(): String

    @JvmStatic
    external fun nativeFundingAddress(configPath: String, databasePrefix: String?): String

    @JvmStatic
    external fun nativePrepareCkb(configPath: String, databasePrefix: String?, logLevel: String?): String

    @JvmStatic
    external fun nativeCancelPrepareCkb(): String

    @JvmStatic
    external fun nativeStart(configPath: String, databasePrefix: String?, logLevel: String?): String

    @JvmStatic
    external fun nativeStop(): String

    @JvmStatic
    external fun nativeNodeInfo(): String

    @JvmStatic
    external fun nativeCkbReadiness(): String

    @JvmStatic
    external fun nativeCkbBalance(): String

    @JvmStatic
    external fun nativeListChannels(includeClosed: Boolean): String

    @JvmStatic
    external fun nativeOpenChannel(
        pubkey: String,
        fundingAmountHex: String,
        isPublic: Boolean,
        oneWay: Boolean,
    ): String

    @JvmStatic
    external fun nativeNewInvoice(
        amountHex: String,
        description: String?,
        allowTrampolineMode: Int,
    ): String

    @JvmStatic
    external fun nativeConnectPeer(address: String, save: Boolean): String

    @JvmStatic
    external fun nativeListPeers(): String

    @JvmStatic
    external fun nativeSendPayment(
        invoice: String?,
        targetPubkey: String?,
        amountHex: String?,
        maxFeeAmountHex: String?,
        trampolineHopsJson: String?,
        dryRun: Boolean,
    ): String

    @JvmStatic
    external fun nativeBuildRouter(hopsInfoJson: String, amountHex: String?): String

    @JvmStatic
    external fun nativeSendPaymentWithRouter(
        routerJson: String,
        invoice: String?,
        paymentHash: String?,
        dryRun: Boolean,
    ): String

    @JvmStatic
    external fun nativeGetPayment(paymentHash: String): String

    @JvmStatic
    external fun nativeListPayments(limit: Long): String
}
