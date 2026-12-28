package com.ebube.fiberstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class ChannelFundingTest {
    @Test
    fun acceptsValidFundingAmountsAboveReserve() {
        val p250 = FiberRuntime.parseChannelFundingPlan("250")
        assertNull(p250.error)
        assertNotNull(p250.plan)
        assertEquals(BigInteger("25000000000"), p250.plan?.fundingShannons)
        assertEquals("0x5d21dba00", p250.plan?.fundingShannonsHex)
        assertEquals("250 CKB", p250.plan?.fundingCkbDisplay)
        assertEquals("150 CKB", p250.plan?.spendableCkbDisplay)

        val p300Half = FiberRuntime.parseChannelFundingPlan("300.5")
        assertNull(p300Half.error)
        assertEquals("0x6ff1e9c80", p300Half.plan?.fundingShannonsHex)
        assertEquals("200.5 CKB", p300Half.plan?.spendableCkbDisplay)

        val pMinPlusOneShannon = FiberRuntime.parseChannelFundingPlan("100.00000001")
        assertNull(pMinPlusOneShannon.error)
        assertEquals(BigInteger("10000000001"), pMinPlusOneShannon.plan?.fundingShannons)
        assertEquals("0x2540be401", pMinPlusOneShannon.plan?.fundingShannonsHex)
        assertEquals("0.00000001 CKB", pMinPlusOneShannon.plan?.spendableCkbDisplay)
    }

    @Test
    fun rejectsEmptyInvalidBelowOrEqualReserveAndOverflowAmounts() {
        val invalidInputs = listOf(
            "",
            "   ",
            "abc",
            "0",
            "-50",
            "99.99999999",
            "100",
            "100.123456789",
            "184467440737.09551615",
            "99999999999999",
        )
        for (input in invalidInputs) {
            val result = FiberRuntime.parseChannelFundingPlan(input)
            assertNull("Expected '$input' to be rejected", result.plan)
            assertFalse("Expected error message for '$input'", result.error.isNullOrBlank())
        }
        val exactReserve = FiberRuntime.parseChannelFundingPlan("100")
        assertTrue(exactReserve.error.orEmpty().contains("100 CKB"))
    }

    @Test
    fun detectsRetryablePeerInitErrorsOnly() {
        assertTrue(
            FiberRuntime.isOpenChannelInitRetryable(
                "Peer 032329's feature not found, waiting for peer to send Init message",
            ),
        )
        assertTrue(
            FiberRuntime.isOpenChannelInitRetryable(
                "waiting for peer to send init",
            ),
        )
        assertTrue(
            FiberRuntime.isOpenChannelInitRetryable(
                "channel open aborted before Init message arrived",
            ),
        )
        assertFalse(
            FiberRuntime.isOpenChannelInitRetryable(
                "Insufficient balance to fund channel",
            ),
        )
        assertFalse(
            FiberRuntime.isOpenChannelInitRetryable(
                "CHANNEL_V2 is required",
            ),
        )
        assertFalse(FiberRuntime.isOpenChannelInitRetryable(null))
    }
}
