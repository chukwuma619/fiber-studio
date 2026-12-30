package com.ebube.fiberstudio

import android.content.Context
import android.content.SharedPreferences

object RuntimeConfigStore {
    const val STUDIO_LSP_TESTNET_PUBKEY =
        "0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e"
    const val STUDIO_LSP_TESTNET_MULTIADDR =
        "/ip4/89.167.51.39/tcp/8228/p2p/QmbR399QwPLJTfW8QE3LukD1f5aHZENqw6CkaT2AYhZZZS"
    const val STUDIO_WATCHTOWER_TESTNET_URL = "https://watchtower.backr.site"

    private const val PREFS_NAME = "fiber_runtime_config"
    private const val KEY_DISABLE_JIT = "disable_jit"
    private const val KEY_JIT_LSP_PUBKEY = "jit_lsp_pubkey"
    private const val KEY_JIT_MAX_AMOUNT_SHANNONS = "jit_max_amount_shannons"
    private const val KEY_JIT_MAX_OPEN_FEE_SHANNONS = "jit_max_open_fee_shannons"
    private const val KEY_DISABLE_SYNC_NETWORK_GRAPH = "disable_sync_network_graph"
    private const val KEY_DISABLE_BUILT_IN_WATCHTOWER = "disable_built_in_watchtower"
    private const val KEY_STANDALONE_WATCHTOWER_RPC_URL = "standalone_watchtower_rpc_url"
    private const val KEY_STANDALONE_WATCHTOWER_TOKEN = "standalone_watchtower_token"
    private const val KEY_PEER_FUNDING_LIVENESS_RPC_URL = "peer_funding_liveness_rpc_url"
    private const val KEY_OPERATIONAL_LAG_TOLERANCE = "operational_lag_tolerance"
    private const val KEY_HISTORY_START_BLOCK = "history_start_block"

    private val TOP_LEVEL_SECTION_REGEX = Regex("""^([a-zA-Z0-9_]+):\s*(#.*)?$""")
    private val SECTION_KEY_REGEX = Regex("""^  ([a-zA-Z0-9_]+):.*$""")
    private val NESTED_JIT_KEY_REGEX = Regex("""^    ([a-zA-Z0-9_]+):.*$""")
    private val LEGACY_FLAT_JIT_KEYS = setOf(
        "jit_lsp_pubkey",
        "jit_max_amount",
        "jit_max_open_fee",
    )
    private val PUBKEY_HEX_REGEX = Regex("""^[0-9a-fA-F]{66}$""")
    private val DIGITS_REGEX = Regex("""^[0-9]+$""")
    private val HEX_BLOCK_REGEX = Regex("""^0x[0-9a-fA-F]+$""")

    data class RuntimeConfigOverrides(
        val disableJit: Boolean = false,
        val jitLspPubkey: String = "",
        val jitMaxAmountShannons: String = "",
        val jitMaxOpenFeeShannons: String = "",
        val disableSyncNetworkGraph: Boolean = false,
        val disableBuiltInWatchtower: Boolean = false,
        val standaloneWatchtowerRpcUrl: String = "",
        val standaloneWatchtowerToken: String = "",
        val peerFundingLivenessRpcUrl: String = "",
        val operationalLagTolerance: String = "",
        val historyStartBlock: String = "",
    )

    fun studioLspTestnetPreset(existing: RuntimeConfigOverrides): RuntimeConfigOverrides =
        existing.copy(
            disableJit = false,
            jitLspPubkey = STUDIO_LSP_TESTNET_PUBKEY,
            jitMaxAmountShannons = "90000000000",
            jitMaxOpenFeeShannons = "1000000000",
            disableSyncNetworkGraph = true,
            disableBuiltInWatchtower = false,
            operationalLagTolerance = "20",
        )

    fun validate(overrides: RuntimeConfigOverrides): String? {
        val stringFields = listOf(
            "jit_lsp_pubkey" to overrides.jitLspPubkey,
            "jit_max_amount" to overrides.jitMaxAmountShannons,
            "jit_max_open_fee" to overrides.jitMaxOpenFeeShannons,
            "standalone_watchtower_rpc_url" to overrides.standaloneWatchtowerRpcUrl,
            "standalone_watchtower_token" to overrides.standaloneWatchtowerToken,
            "peer_funding_liveness_rpc_url" to overrides.peerFundingLivenessRpcUrl,
            "operational_lag_tolerance" to overrides.operationalLagTolerance,
            "history_start_block" to overrides.historyStartBlock,
        )
        for ((name, raw) in stringFields) {
            if (raw.contains('\n') || raw.contains('\r')) {
                return "$name must not contain newline characters"
            }
        }

        val pubkey = overrides.jitLspPubkey.trim()
        if (pubkey.isNotEmpty()) {
            val stripped = if (pubkey.startsWith("0x") || pubkey.startsWith("0X")) {
                pubkey.substring(2)
            } else {
                pubkey
            }
            if (!PUBKEY_HEX_REGEX.matches(stripped)) {
                return "jit_lsp_pubkey must be 66 hex characters (33-byte compressed pubkey)"
            }
        }

        val maxAmount = overrides.jitMaxAmountShannons.trim()
        if (maxAmount.isNotEmpty() && !DIGITS_REGEX.matches(maxAmount)) {
            return "jit_max_amount must be an unsigned integer in shannons"
        }

        val maxOpenFee = overrides.jitMaxOpenFeeShannons.trim()
        if (maxOpenFee.isNotEmpty() && !DIGITS_REGEX.matches(maxOpenFee)) {
            return "jit_max_open_fee must be an unsigned integer in shannons"
        }

        val lagTolerance = overrides.operationalLagTolerance.trim()
        if (lagTolerance.isNotEmpty()) {
            if (!DIGITS_REGEX.matches(lagTolerance) || lagTolerance.toULongOrNull() == null) {
                return "operational_lag_tolerance must be a valid u64 integer"
            }
        }

        val historyStart = overrides.historyStartBlock.trim()
        if (historyStart.isNotEmpty() && !HEX_BLOCK_REGEX.matches(historyStart)) {
            return "history_start_block must be a hex string starting with 0x"
        }

        val watchtowerUrl = overrides.standaloneWatchtowerRpcUrl.trim()
        if (watchtowerUrl.isNotEmpty() &&
            !watchtowerUrl.startsWith("https://") &&
            !watchtowerUrl.startsWith("http://")
        ) {
            return "standalone_watchtower_rpc_url must start with https:// or http://"
        }

        val livenessUrl = overrides.peerFundingLivenessRpcUrl.trim()
        if (livenessUrl.isNotEmpty() &&
            !livenessUrl.startsWith("https://") &&
            !livenessUrl.startsWith("http://")
        ) {
            return "peer_funding_liveness_rpc_url must start with https:// or http://"
        }

        return null
    }

    fun applyOverridesToYaml(baseYaml: String, overrides: RuntimeConfigOverrides): String {
        val jitOverrides = linkedMapOf<String, String>()
        if (!overrides.disableJit) {
            overrides.jitLspPubkey.trim().takeIf { it.isNotEmpty() }?.let {
                jitOverrides["lsp_pubkey"] = yamlQuote(it)
            }
            overrides.jitMaxAmountShannons.trim().takeIf { it.isNotEmpty() }?.let {
                jitOverrides["max_amount"] = it
            }
            overrides.jitMaxOpenFeeShannons.trim().takeIf { it.isNotEmpty() }?.let {
                jitOverrides["max_open_fee"] = it
            }
        }
        val stripLegacyFlatJit = overrides.disableJit || jitOverrides.isNotEmpty()

        val fiberOverrides = linkedMapOf<String, String>()
        if (overrides.disableSyncNetworkGraph) {
            fiberOverrides["sync_network_graph"] = "false"
        }
        if (overrides.disableBuiltInWatchtower) {
            fiberOverrides["disable_built_in_watchtower"] = "true"
        }
        overrides.standaloneWatchtowerRpcUrl.trim().takeIf { it.isNotEmpty() }?.let {
            fiberOverrides["standalone_watchtower_rpc_url"] = yamlQuote(it)
        }
        overrides.standaloneWatchtowerToken.trim().takeIf { it.isNotEmpty() }?.let {
            fiberOverrides["standalone_watchtower_token"] = yamlQuote(it)
        }

        val lightClientOverrides = linkedMapOf<String, String>()
        overrides.peerFundingLivenessRpcUrl.trim().takeIf { it.isNotEmpty() }?.let {
            lightClientOverrides["peer_funding_liveness_rpc_url"] = yamlQuote(it)
        }
        overrides.operationalLagTolerance.trim().takeIf { it.isNotEmpty() }?.let {
            lightClientOverrides["operational_lag_tolerance"] = it
        }
        overrides.historyStartBlock.trim().takeIf { it.isNotEmpty() }?.let {
            lightClientOverrides["history_start_block"] = yamlQuote(it)
        }

        val sectionMap = linkedMapOf<String, LinkedHashMap<String, String>>()
        if (fiberOverrides.isNotEmpty()) {
            sectionMap["fiber"] = fiberOverrides
        }
        if (lightClientOverrides.isNotEmpty()) {
            sectionMap["ckb_light_client"] = lightClientOverrides
        }

        if (sectionMap.isEmpty() && jitOverrides.isEmpty() && !overrides.disableJit) {
            return baseYaml
        }

        val emittedKeysBySection = mutableMapOf<String, MutableSet<String>>()
        val emittedJitKeys = mutableSetOf<String>()
        val seenSections = mutableSetOf<String>()
        val outputLines = mutableListOf<String>()
        val inputLines = baseYaml.split('\n')

        var currentSection: String? = null
        var insideJitBlock = false
        var seenJitBlock = false

        fun nextSignificantIndent(fromIndex: Int): Int? {
            for (j in fromIndex until inputLines.size) {
                val candidate = inputLines[j]
                if (TOP_LEVEL_SECTION_REGEX.matches(candidate)) {
                    return 0
                }
                val trimmed = candidate.trimStart()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                    return candidate.length - trimmed.length
                }
            }
            return null
        }

        fun flushPendingJitKeys() {
            for ((key, formattedValue) in jitOverrides) {
                if (emittedJitKeys.add(key)) {
                    outputLines.add("    $key: $formattedValue")
                }
            }
        }

        fun flushPendingKeys(sectionName: String?) {
            if (sectionName == null) return
            if (sectionName == "fiber" && insideJitBlock) {
                if (!overrides.disableJit) {
                    flushPendingJitKeys()
                }
                insideJitBlock = false
            }
            val overridesForSection = sectionMap[sectionName]
            if (overridesForSection != null) {
                val emitted = emittedKeysBySection.getOrPut(sectionName) { mutableSetOf() }
                for ((key, formattedValue) in overridesForSection) {
                    if (emitted.add(key)) {
                        outputLines.add("  $key: $formattedValue")
                    }
                }
            }
            if (sectionName == "fiber" &&
                !seenJitBlock &&
                !overrides.disableJit &&
                jitOverrides.isNotEmpty()
            ) {
                outputLines.add("  jit:")
                flushPendingJitKeys()
                seenJitBlock = true
            }
        }

        for ((index, line) in inputLines.withIndex()) {
            val sectionMatch = TOP_LEVEL_SECTION_REGEX.matchEntire(line)
            if (sectionMatch != null) {
                flushPendingKeys(currentSection)
                currentSection = sectionMatch.groupValues[1]
                seenSections.add(currentSection)
                outputLines.add(line)
                continue
            }

            if (currentSection == "fiber" && insideJitBlock) {
                val trimmed = line.trimStart()
                val indent = line.length - trimmed.length
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    val nextIndent = nextSignificantIndent(index + 1)
                    if (nextIndent != null && nextIndent > 2) {
                        if (!overrides.disableJit) {
                            outputLines.add(line)
                        }
                        continue
                    }
                    if (!overrides.disableJit) {
                        flushPendingJitKeys()
                    }
                    insideJitBlock = false
                    outputLines.add(line)
                    continue
                }
                if (indent > 2) {
                    if (overrides.disableJit) {
                        continue
                    }
                    val nestedMatch = NESTED_JIT_KEY_REGEX.matchEntire(line)
                    if (nestedMatch != null) {
                        val nestedKey = nestedMatch.groupValues[1]
                        val replacement = jitOverrides[nestedKey]
                        if (replacement != null) {
                            if (emittedJitKeys.add(nestedKey)) {
                                outputLines.add("    $nestedKey: $replacement")
                            }
                            continue
                        }
                    }
                    outputLines.add(line)
                    continue
                }
                if (!overrides.disableJit) {
                    flushPendingJitKeys()
                }
                insideJitBlock = false
            }

            if (currentSection != null) {
                val keyMatch = SECTION_KEY_REGEX.matchEntire(line)
                if (keyMatch != null) {
                    val key = keyMatch.groupValues[1]
                    if (currentSection == "fiber" &&
                        stripLegacyFlatJit &&
                        key in LEGACY_FLAT_JIT_KEYS
                    ) {
                        continue
                    }
                    if (currentSection == "fiber" &&
                        key == "jit" &&
                        (overrides.disableJit || jitOverrides.isNotEmpty())
                    ) {
                        seenJitBlock = true
                        insideJitBlock = true
                        if (!overrides.disableJit) {
                            outputLines.add(line)
                        }
                        continue
                    }
                    val overridesForSection = sectionMap[currentSection]
                    val replacement = overridesForSection?.get(key)
                    if (replacement != null) {
                        val emitted =
                            emittedKeysBySection.getOrPut(currentSection) { mutableSetOf() }
                        if (emitted.add(key)) {
                            outputLines.add("  $key: $replacement")
                        }
                        continue
                    }
                }
            }

            outputLines.add(line)
        }

        flushPendingKeys(currentSection)

        val missingSections = sectionMap.keys.toMutableSet()
        if (!seenSections.contains("fiber") && !overrides.disableJit && jitOverrides.isNotEmpty()) {
            missingSections.add("fiber")
        }
        val orderedSections = listOf("fiber", "ckb_light_client").filter { it in missingSections } +
            missingSections.filter { it != "fiber" && it != "ckb_light_client" }
        for (sectionName in orderedSections) {
            if (!seenSections.contains(sectionName)) {
                if (outputLines.isNotEmpty() && outputLines.last().isNotEmpty()) {
                    outputLines.add("")
                }
                outputLines.add("$sectionName:")
                sectionMap[sectionName]?.forEach { (key, formattedValue) ->
                    outputLines.add("  $key: $formattedValue")
                }
                if (sectionName == "fiber" && !overrides.disableJit && jitOverrides.isNotEmpty()) {
                    outputLines.add("  jit:")
                    flushPendingJitKeys()
                }
            }
        }

        return outputLines.joinToString("\n")
    }

    fun redactedSummary(overrides: RuntimeConfigOverrides): String {
        val parts = mutableListOf<String>()
        if (overrides.disableJit) {
            parts.add("disable_jit=true")
        } else {
            overrides.jitLspPubkey.trim().takeIf { it.isNotEmpty() }?.let {
                parts.add("jit_lsp_pubkey=$it")
            }
            overrides.jitMaxAmountShannons.trim().takeIf { it.isNotEmpty() }?.let {
                parts.add("jit_max_amount=$it")
            }
            overrides.jitMaxOpenFeeShannons.trim().takeIf { it.isNotEmpty() }?.let {
                parts.add("jit_max_open_fee=$it")
            }
        }
        if (overrides.disableSyncNetworkGraph) {
            parts.add("sync_network_graph=false")
        }
        if (overrides.disableBuiltInWatchtower) {
            parts.add("disable_built_in_watchtower=true")
        }
        overrides.standaloneWatchtowerRpcUrl.trim().takeIf { it.isNotEmpty() }?.let {
            parts.add("standalone_watchtower_rpc_url=$it")
        }
        val tokenLen = overrides.standaloneWatchtowerToken.trim().length
        parts.add(
            if (tokenLen > 0) {
                "standalone_watchtower_token=<set ($tokenLen chars)>"
            } else {
                "standalone_watchtower_token=<unset>"
            },
        )
        overrides.peerFundingLivenessRpcUrl.trim().takeIf { it.isNotEmpty() }?.let {
            parts.add("peer_funding_liveness_rpc_url=$it")
        }
        overrides.operationalLagTolerance.trim().takeIf { it.isNotEmpty() }?.let {
            parts.add("operational_lag_tolerance=$it")
        }
        overrides.historyStartBlock.trim().takeIf { it.isNotEmpty() }?.let {
            parts.add("history_start_block=$it")
        }
        return parts.joinToString(", ")
    }

    fun load(context: Context): RuntimeConfigOverrides {
        val prefs = prefs(context)
        return RuntimeConfigOverrides(
            disableJit = prefs.getBoolean(KEY_DISABLE_JIT, false),
            jitLspPubkey = prefs.getString(KEY_JIT_LSP_PUBKEY, "") ?: "",
            jitMaxAmountShannons = prefs.getString(KEY_JIT_MAX_AMOUNT_SHANNONS, "") ?: "",
            jitMaxOpenFeeShannons = prefs.getString(KEY_JIT_MAX_OPEN_FEE_SHANNONS, "") ?: "",
            disableSyncNetworkGraph = prefs.getBoolean(KEY_DISABLE_SYNC_NETWORK_GRAPH, false),
            disableBuiltInWatchtower = prefs.getBoolean(KEY_DISABLE_BUILT_IN_WATCHTOWER, false),
            standaloneWatchtowerRpcUrl =
                prefs.getString(KEY_STANDALONE_WATCHTOWER_RPC_URL, "") ?: "",
            standaloneWatchtowerToken =
                prefs.getString(KEY_STANDALONE_WATCHTOWER_TOKEN, "") ?: "",
            peerFundingLivenessRpcUrl =
                prefs.getString(KEY_PEER_FUNDING_LIVENESS_RPC_URL, "") ?: "",
            operationalLagTolerance = prefs.getString(KEY_OPERATIONAL_LAG_TOLERANCE, "") ?: "",
            historyStartBlock = prefs.getString(KEY_HISTORY_START_BLOCK, "") ?: "",
        )
    }

    fun save(context: Context, overrides: RuntimeConfigOverrides) {
        prefs(context)
            .edit()
            .putBoolean(KEY_DISABLE_JIT, overrides.disableJit)
            .putString(KEY_JIT_LSP_PUBKEY, overrides.jitLspPubkey.trim())
            .putString(KEY_JIT_MAX_AMOUNT_SHANNONS, overrides.jitMaxAmountShannons.trim())
            .putString(KEY_JIT_MAX_OPEN_FEE_SHANNONS, overrides.jitMaxOpenFeeShannons.trim())
            .putBoolean(KEY_DISABLE_SYNC_NETWORK_GRAPH, overrides.disableSyncNetworkGraph)
            .putBoolean(KEY_DISABLE_BUILT_IN_WATCHTOWER, overrides.disableBuiltInWatchtower)
            .putString(
                KEY_STANDALONE_WATCHTOWER_RPC_URL,
                overrides.standaloneWatchtowerRpcUrl.trim(),
            )
            .putString(KEY_STANDALONE_WATCHTOWER_TOKEN, overrides.standaloneWatchtowerToken.trim())
            .putString(
                KEY_PEER_FUNDING_LIVENESS_RPC_URL,
                overrides.peerFundingLivenessRpcUrl.trim(),
            )
            .putString(KEY_OPERATIONAL_LAG_TOLERANCE, overrides.operationalLagTolerance.trim())
            .putString(KEY_HISTORY_START_BLOCK, overrides.historyStartBlock.trim())
            .apply()
    }

    fun reset(context: Context): RuntimeConfigOverrides {
        prefs(context).edit().clear().apply()
        return RuntimeConfigOverrides()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun yamlQuote(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        return "\"$escaped\""
    }
}
