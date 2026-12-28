package com.ebube.fiberstudio

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Locale

object FiberFormatters {
    private val SHANNONS_PER_CKB = BigDecimal("100000000")

    data class PrepareProgress(
        val status: String,
        val title: String,
        val detail: String,
        val percent: Int?,
        val historyStartBlock: Long?,
    )

    data class NodeSummary(
        val pubkey: String,
        val version: String,
        val commitHash: String,
        val peersCount: Long,
        val channelCount: Long,
        val pendingChannelCount: Long,
    )

    data class BalanceSummary(
        val capacityCkb: String,
        val cellCount: Long,
        val ready: Boolean,
        val lag: Long?,
        val capacityShannons: BigInteger = BigInteger.ZERO,
    )

    data class ReadinessSummary(
        val ready: Boolean,
        val tipBlock: Long?,
        val indexedBlock: Long?,
        val lag: Long?,
        val maxLag: Long?,
        val reason: String?,
    )

    data class ChannelSummary(
        val channelId: String,
        val peerPubkey: String,
        val stateName: String,
        val isPublic: Boolean,
        val enabled: Boolean,
        val localCkb: String,
        val remoteCkb: String,
        val localShannons: BigInteger,
        val remoteShannons: BigInteger,
        val failureDetail: String?,
    )

    data class PeerSummary(
        val pubkey: String,
        val address: String,
    )

    data class PaymentSummary(
        val paymentHash: String,
        val status: String,
        val feeCkb: String,
        val failedError: String?,
        val createdAtMs: Long?,
    )

    fun parseHexBigInteger(raw: String?): BigInteger? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return runCatching {
            if (trimmed.startsWith("0x", ignoreCase = true)) {
                val hex = trimmed.substring(2)
                if (hex.isEmpty()) BigInteger.ZERO else BigInteger(hex, 16)
            } else {
                BigInteger(trimmed, 10)
            }
        }.getOrNull()
    }

    fun parseHexLong(raw: String?): Long? {
        val value = parseHexBigInteger(raw) ?: return null
        return runCatching { value.longValueExact() }.getOrNull()
    }

    fun shannonsToCkbString(shannons: BigInteger): String {
        val ckb = BigDecimal(shannons).divide(SHANNONS_PER_CKB)
        val normalized = ckb.stripTrailingZeros()
        val plain = if (normalized.compareTo(BigDecimal.ZERO) == 0) {
            "0"
        } else {
            normalized.toPlainString()
        }
        return "$plain CKB"
    }

    fun shannonsHexToCkbString(raw: String?): String {
        val value = parseHexBigInteger(raw) ?: return "0 CKB"
        return shannonsToCkbString(value)
    }

    fun truncateMiddle(value: String, head: Int = 10, tail: Int = 8): String {
        val trimmed = value.trim()
        if (trimmed.length <= head + tail + 3) {
            return trimmed
        }
        return "${trimmed.take(head)}…${trimmed.takeLast(tail)}"
    }

    fun formatBlockNumber(block: Long?): String {
        if (block == null) return "—"
        return NumberFormat.getIntegerInstance(Locale.US).format(block)
    }

    fun parsePrepareProgress(
        statusCode: Int,
        json: String,
        knownStartBlock: Long?,
    ): PrepareProgress {
        val obj = runCatching { JSONObject(json) }.getOrNull()
        val status = obj?.optString("status", "")?.takeIf { it.isNotEmpty() }
            ?: if (statusCode == 0) "ready" else "failed"

        return when (status) {
            "initializing" -> PrepareProgress(
                status = status,
                title = "Initializing CKB light client…",
                detail = "Loading local state and wallet keys",
                percent = null,
                historyStartBlock = knownStartBlock,
            )
            "wallet_birthday" -> {
                val startBlock = obj?.optLongOrNull("history_start_block") ?: knownStartBlock
                val source = obj?.optString("source", "")?.takeIf { it.isNotEmpty() } ?: "configured"
                PrepareProgress(
                    status = status,
                    title = "Wallet scan origin resolved",
                    detail = "Starting from block #${formatBlockNumber(startBlock)} ($source)",
                    percent = 5,
                    historyStartBlock = startBlock,
                )
            }
            "connecting" -> {
                val connected = obj?.optInt("connected_peers", 0) ?: 0
                val required = obj?.optInt("required_peers", 4) ?: 4
                val tip = obj?.optLongOrNull("tip_block_number")
                val tipPart = if (tip != null && tip > 0) " · tip #${formatBlockNumber(tip)}" else ""
                val pct = if (required > 0) {
                    (5 + (connected.coerceIn(0, required) * 20) / required)
                } else {
                    15
                }
                PrepareProgress(
                    status = status,
                    title = "Connecting to CKB peers ($connected/$required)",
                    detail = "Discovering light client peers$tipPart",
                    percent = pct,
                    historyStartBlock = knownStartBlock,
                )
            }
            "syncing_headers" -> {
                val connected = obj?.optInt("connected_peers", 0) ?: 0
                val required = obj?.optInt("required_peers", 4) ?: 4
                val tip = obj?.optLongOrNull("tip_block_number")
                PrepareProgress(
                    status = status,
                    title = "Syncing block headers…",
                    detail = "Peers $connected/$required · tip #${formatBlockNumber(tip)}",
                    percent = 30,
                    historyStartBlock = knownStartBlock,
                )
            }
            "syncing_scripts" -> {
                val tip = obj?.optLongOrNull("tip_block_number")
                val slowest = obj?.optLongOrNull("slowest_script_block_number")
                val percent = computeScanPercent(knownStartBlock, slowest, tip)
                val title = if (percent != null) {
                    "Scanning blocks ($percent%)"
                } else {
                    "Scanning wallet scripts…"
                }
                val detail = if (slowest != null && tip != null) {
                    "Block #${formatBlockNumber(slowest)} of #${formatBlockNumber(tip)}"
                } else {
                    "Filtering chain history for your wallet"
                }
                PrepareProgress(
                    status = status,
                    title = title,
                    detail = detail,
                    percent = percent,
                    historyStartBlock = knownStartBlock,
                )
            }
            "ready" -> {
                val skipped = obj?.optBoolean("skipped", false) == true
                PrepareProgress(
                    status = status,
                    title = "Light client synced",
                    detail = if (skipped) "Ready (external RPC mode)" else "Ready to start Fiber node",
                    percent = 100,
                    historyStartBlock = knownStartBlock,
                )
            }
            else -> {
                val reason = obj?.optString("error", "")?.takeIf { it.isNotEmpty() }
                    ?: obj?.optString("reason", "")?.takeIf { it.isNotEmpty() }
                    ?: "Preparation failed (status=$statusCode)"
                PrepareProgress(
                    status = "failed",
                    title = "CKB sync failed",
                    detail = reason,
                    percent = null,
                    historyStartBlock = knownStartBlock,
                )
            }
        }
    }

    private fun computeScanPercent(start: Long?, current: Long?, tip: Long?): Int? {
        if (tip == null || current == null || start == null || tip <= start) {
            return null
        }
        val clamped = current.coerceIn(start, tip)
        val ratio = (clamped - start).toDouble() / (tip - start).toDouble()
        return (35 + (ratio * 64.0)).toInt().coerceIn(35, 99)
    }

    fun parseNodeInfo(json: String): NodeSummary? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        return NodeSummary(
            pubkey = obj.optString("pubkey", ""),
            version = obj.optString("version", ""),
            commitHash = obj.optString("commit_hash", ""),
            peersCount = obj.optFlexibleLong("peers_count") ?: 0L,
            channelCount = obj.optFlexibleLong("channel_count") ?: 0L,
            pendingChannelCount = obj.optFlexibleLong("pending_channel_count") ?: 0L,
        )
    }

    fun parseCkbBalance(json: String): BalanceSummary? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val ckbField = obj.optString("capacity_ckb", "").trim()
        val shannonsRaw = obj.optString("capacity_shannons", "")
        val capacityShannons = parseHexBigInteger(shannonsRaw)
            ?: ckbField.toBigDecimalOrNull()?.multiply(SHANNONS_PER_CKB)?.toBigInteger()
            ?: BigInteger.ZERO
        val capacityCkb = if (ckbField.isNotEmpty()) {
            val formatted = ckbField.toBigDecimalOrNull()?.stripTrailingZeros()?.let {
                if (it.compareTo(BigDecimal.ZERO) == 0) "0" else it.toPlainString()
            } ?: ckbField
            "$formatted CKB"
        } else {
            shannonsHexToCkbString(shannonsRaw)
        }
        return BalanceSummary(
            capacityCkb = capacityCkb,
            cellCount = obj.optFlexibleLong("cell_count") ?: 0L,
            ready = obj.optBoolean("ready", false),
            lag = obj.optFlexibleLong("lag"),
            capacityShannons = capacityShannons,
        )
    }

    fun parseCkbReadiness(json: String): ReadinessSummary? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        return ReadinessSummary(
            ready = obj.optBoolean("ready", false),
            tipBlock = obj.optFlexibleLong("tip_block_number"),
            indexedBlock = obj.optFlexibleLong("indexed_block_number"),
            lag = obj.optFlexibleLong("lag"),
            maxLag = obj.optFlexibleLong("max_acceptable_lag"),
            reason = obj.optString("reason", "").takeIf { it.isNotEmpty() && it != "null" },
        )
    }

    fun parseChannels(json: String): List<ChannelSummary> {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val arr = obj.optJSONArray("channels") ?: return emptyList()
        val result = ArrayList<ChannelSummary>(arr.length())
        for (i in 0 until arr.length()) {
            val ch = arr.optJSONObject(i) ?: continue
            val localShannons = parseHexBigInteger(ch.optString("local_balance", "0x0")) ?: BigInteger.ZERO
            val remoteShannons = parseHexBigInteger(ch.optString("remote_balance", "0x0")) ?: BigInteger.ZERO
            val stateVal = ch.opt("state")
            val stateName = when (stateVal) {
                is JSONObject -> stateVal.optString("state_name", "Unknown")
                is String -> stateVal
                else -> "Unknown"
            }
            val failureDetail = ch.optString("failure_detail", "")
                .takeIf { it.isNotEmpty() && it != "null" }
            result.add(
                ChannelSummary(
                    channelId = ch.optString("channel_id", ""),
                    peerPubkey = ch.optString("pubkey", ""),
                    stateName = stateName,
                    isPublic = ch.optBoolean("is_public", false),
                    enabled = ch.optBoolean("enabled", true),
                    localCkb = shannonsToCkbString(localShannons),
                    remoteCkb = shannonsToCkbString(remoteShannons),
                    localShannons = localShannons,
                    remoteShannons = remoteShannons,
                    failureDetail = failureDetail,
                ),
            )
        }
        return result
    }

    fun parsePeers(json: String): List<PeerSummary> {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val arr = obj.optJSONArray("peers") ?: return emptyList()
        val result = ArrayList<PeerSummary>(arr.length())
        for (i in 0 until arr.length()) {
            val peer = arr.optJSONObject(i) ?: continue
            result.add(
                PeerSummary(
                    pubkey = peer.optString("pubkey", ""),
                    address = peer.optString("address", ""),
                ),
            )
        }
        return result
    }

    fun parsePayment(json: String): PaymentSummary? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        return parsePaymentObject(obj)
    }

    fun parsePayments(json: String): List<PaymentSummary> {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val arr: JSONArray = obj.optJSONArray("payments") ?: return emptyList()
        val result = ArrayList<PaymentSummary>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            result.add(parsePaymentObject(item))
        }
        return result
    }

    private fun parsePaymentObject(obj: JSONObject): PaymentSummary {
        val failedError = obj.optString("failed_error", "")
            .takeIf { it.isNotEmpty() && it != "null" }
        return PaymentSummary(
            paymentHash = obj.optString("payment_hash", ""),
            status = obj.optString("status", "Unknown"),
            feeCkb = shannonsHexToCkbString(obj.optString("fee", "0x0")),
            failedError = failedError,
            createdAtMs = obj.optFlexibleLong("created_at"),
        )
    }

    private fun JSONObject.optLongOrNull(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return optFlexibleLong(key)
    }

    private fun JSONObject.optFlexibleLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        val raw = opt(key)
        return when (raw) {
            is Number -> raw.toLong()
            is String -> parseHexLong(raw)
            else -> null
        }
    }
}
