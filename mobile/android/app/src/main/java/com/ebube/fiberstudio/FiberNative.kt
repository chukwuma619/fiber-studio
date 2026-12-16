package com.ebube.fiberstudio

object FiberNative {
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

    fun version(): String {
        val error = ensureLoaded()
        if (error != null) {
            return error
        }
        return nativeVersion()
    }

    @JvmStatic
    external fun nativeVersion(): String
}
