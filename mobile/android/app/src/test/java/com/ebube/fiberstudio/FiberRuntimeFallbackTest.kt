package com.ebube.fiberstudio

import com.ebube.fiberstudio.FiberRuntime.NativeResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FiberRuntimeFallbackTest {
    @Test
    fun triggersFallbackOnNoPathErrorsAndFailedPaymentJson() {
        assertTrue(
            FiberRuntime.shouldFallbackToDefaultTrampoline(
                NativeResult.error("Build payment route error: NoPathFound"),
                explicitTrampolineHopsJson = null,
                dryRun = false,
            ),
        )
        assertTrue(
            FiberRuntime.shouldFallbackToDefaultTrampoline(
                NativeResult.error("No path found to destination"),
                explicitTrampolineHopsJson = "   ",
                dryRun = false,
            ),
        )
        val failedPaymentJson = """
            {
              "payment_hash": "0xabc123",
              "status": "Failed",
              "fee": "0x0",
              "failed_error": "Failed to build route: NoPathFound"
            }
        """.trimIndent()
        assertTrue(
            FiberRuntime.shouldFallbackToDefaultTrampoline(
                NativeResult.ok(failedPaymentJson),
                explicitTrampolineHopsJson = null,
                dryRun = false,
            ),
        )
    }

    @Test
    fun skipsFallbackForExcludedErrorsExplicitHopsDryRunAndSuccess() {
        assertFalse(
            FiberRuntime.shouldFallbackToDefaultTrampoline(
                NativeResult.error("Failed to build route: InsufficientBalance"),
                explicitTrampolineHopsJson = null,
                dryRun = false,
            ),
        )
        assertFalse(
            FiberRuntime.shouldFallbackToDefaultTrampoline(
                NativeResult.error("max_fee_amount does not cover the invoice JIT open fee"),
                explicitTrampolineHopsJson = null,
                dryRun = false,
            ),
        )
        assertFalse(
            FiberRuntime.shouldFallbackToDefaultTrampoline(
                NativeResult.error("Failed to build route: NoPathFound"),
                explicitTrampolineHopsJson = "[\"032329\"]",
                dryRun = false,
            ),
        )
        assertFalse(
            FiberRuntime.shouldFallbackToDefaultTrampoline(
                NativeResult.error("Failed to build route: NoPathFound"),
                explicitTrampolineHopsJson = null,
                dryRun = true,
            ),
        )
        val successJson = """
            {
              "payment_hash": "0xabc123",
              "status": "Success",
              "fee": "0xbebc20"
            }
        """.trimIndent()
        assertFalse(
            FiberRuntime.shouldFallbackToDefaultTrampoline(
                NativeResult.ok(successJson),
                explicitTrampolineHopsJson = null,
                dryRun = false,
            ),
        )
    }

    @Test
    fun detectsTargetPubkeyMismatchOnFallbackRetry() {
        assertTrue(
            FiberRuntime.isFallbackTargetMismatch(
                NativeResult.error("trampoline_hops must not contain target_pubkey"),
            ),
        )
        assertTrue(
            FiberRuntime.isFallbackTargetMismatch(
                NativeResult.error("invalid trampoline_hops: first hop must not be source/target"),
            ),
        )
        assertFalse(
            FiberRuntime.isFallbackTargetMismatch(
                NativeResult.error("Build payment route error: NoPathFound"),
            ),
        )
        assertFalse(
            FiberRuntime.isFallbackTargetMismatch(
                NativeResult.ok("{}"),
            ),
        )
    }
}
