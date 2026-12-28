package com.ebube.fiberstudio

import java.util.Locale

object InvoiceScanParser {
    private val BECH32_CHARS = Regex("^[a-z0-9]+$")
    private val URI_PREFIXES = listOf("ckb-fiber://", "ckb-fiber:", "fiber://", "fiber:")
    private const val MIN_INVOICE_LENGTH = 20

    sealed class ParseResult {
        data class ValidTestnetInvoice(val invoice: String) : ParseResult()
        data class MainnetRejected(val invoice: String) : ParseResult()
        data class Invalid(val reason: String) : ParseResult()
    }

    fun parse(raw: String?): ParseResult {
        var candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty()) {
            return ParseResult.Invalid("Empty QR code payload")
        }

        val lowerInitial = candidate.lowercase(Locale.US)
        for (prefix in URI_PREFIXES) {
            if (lowerInitial.startsWith(prefix)) {
                candidate = candidate.substring(prefix.length).trim()
                break
            }
        }

        if (candidate.isEmpty()) {
            return ParseResult.Invalid("Not a Fiber testnet invoice (expected fibt1…)")
        }
        if (candidate.any { it.isWhitespace() }) {
            return ParseResult.Invalid("Not a Fiber testnet invoice (contains whitespace)")
        }

        val normalized = candidate.lowercase(Locale.US)
        if (normalized.startsWith("fibb1")) {
            return ParseResult.MainnetRejected(normalized)
        }
        if (normalized.startsWith("fibt1") &&
            normalized.length >= MIN_INVOICE_LENGTH &&
            BECH32_CHARS.matches(normalized)
        ) {
            return ParseResult.ValidTestnetInvoice(normalized)
        }

        return ParseResult.Invalid("Not a Fiber testnet invoice (expected fibt1…)")
    }
}
