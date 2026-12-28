package com.ebube.fiberstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceScanParserTest {
    private val sampleTestnet = "fibt185002705921puuvwwx2j56gfw0pmm6vkggzlg5cdjh289vq2j9eu6ldpv59"
    private val sampleMainnet = "fibb185002705921puuvwwx2j56gfw0pmm6vkggzlg5cdjh289vq2j9eu6ldpv59"

    @Test
    fun parsesLowercaseTestnetInvoice() {
        val result = InvoiceScanParser.parse(sampleTestnet)
        assertEquals(InvoiceScanParser.ParseResult.ValidTestnetInvoice(sampleTestnet), result)
    }

    @Test
    fun normalizesUppercaseAndWhitespace() {
        val result = InvoiceScanParser.parse("  \n${sampleTestnet.uppercase()}\t ")
        assertEquals(InvoiceScanParser.ParseResult.ValidTestnetInvoice(sampleTestnet), result)
    }

    @Test
    fun stripsOptionalFiberUriPrefixes() {
        assertEquals(
            InvoiceScanParser.ParseResult.ValidTestnetInvoice(sampleTestnet),
            InvoiceScanParser.parse("fiber:$sampleTestnet"),
        )
        assertEquals(
            InvoiceScanParser.ParseResult.ValidTestnetInvoice(sampleTestnet),
            InvoiceScanParser.parse("FIBER://$sampleTestnet"),
        )
        assertEquals(
            InvoiceScanParser.ParseResult.ValidTestnetInvoice(sampleTestnet),
            InvoiceScanParser.parse("ckb-fiber:$sampleTestnet"),
        )
        assertEquals(
            InvoiceScanParser.ParseResult.ValidTestnetInvoice(sampleTestnet),
            InvoiceScanParser.parse("CKB-FIBER://$sampleTestnet"),
        )
    }

    @Test
    fun rejectsMainnetInvoices() {
        assertEquals(
            InvoiceScanParser.ParseResult.MainnetRejected(sampleMainnet),
            InvoiceScanParser.parse(sampleMainnet),
        )
        assertEquals(
            InvoiceScanParser.ParseResult.MainnetRejected(sampleMainnet),
            InvoiceScanParser.parse("FIBER:${sampleMainnet.uppercase()}"),
        )
    }

    @Test
    fun rejectsInvalidPayloads() {
        assertTrue(InvoiceScanParser.parse(null) is InvoiceScanParser.ParseResult.Invalid)
        assertTrue(InvoiceScanParser.parse("") is InvoiceScanParser.ParseResult.Invalid)
        assertTrue(InvoiceScanParser.parse("   ") is InvoiceScanParser.ParseResult.Invalid)
        assertTrue(InvoiceScanParser.parse("https://example.com") is InvoiceScanParser.ParseResult.Invalid)
        assertTrue(InvoiceScanParser.parse("fibt1short") is InvoiceScanParser.ParseResult.Invalid)
        assertTrue(InvoiceScanParser.parse("fiber:   ") is InvoiceScanParser.ParseResult.Invalid)
        assertTrue(InvoiceScanParser.parse("$sampleTestnet extra") is InvoiceScanParser.ParseResult.Invalid)
        assertTrue(InvoiceScanParser.parse("${sampleTestnet}_bad!") is InvoiceScanParser.ParseResult.Invalid)
    }
}
