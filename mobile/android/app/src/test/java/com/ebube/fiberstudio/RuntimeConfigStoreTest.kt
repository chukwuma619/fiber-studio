package com.ebube.fiberstudio

import com.ebube.fiberstudio.RuntimeConfigStore.RuntimeConfigOverrides
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeConfigStoreTest {
    private val sampleAssetYaml = """
        fiber:
          listening_addr: "/ip4/0.0.0.0/tcp/8228"
          chain: testnet

        rpc:
          listening_addr: "127.0.0.1:8227"

        ckb:
          rpc_url: "https://testnet.ckb.dev/"

        ckb_light_client:
          history_start_block: "0x1653800"
          trust_pinned_cell_deps: true
          peer_funding_liveness_rpc_url: "https://testnet.ckbapp.dev/"

        services:
          - fiber
          - rpc
          - ckb
    """.trimIndent() + "\n"

    @Test
    fun emptyOverridesPreserveYamlExactly() {
        val merged = RuntimeConfigStore.applyOverridesToYaml(
            sampleAssetYaml,
            RuntimeConfigOverrides(),
        )
        assertEquals(sampleAssetYaml, merged)
    }

    @Test
    fun ckbLightClientOverridesReplaceInPlaceWithoutDuplicates() {
        val overrides = RuntimeConfigOverrides(
            peerFundingLivenessRpcUrl = "https://my-ckb-node.example.com/",
            operationalLagTolerance = "20",
            historyStartBlock = "0x1700000",
        )
        val merged = RuntimeConfigStore.applyOverridesToYaml(sampleAssetYaml, overrides)

        assertEquals(1, countKey(merged, "history_start_block"))
        assertEquals(1, countKey(merged, "peer_funding_liveness_rpc_url"))
        assertEquals(1, countKey(merged, "operational_lag_tolerance"))
        assertTrue(merged.contains("  history_start_block: \"0x1700000\"\n"))
        assertTrue(
            merged.contains(
                "  peer_funding_liveness_rpc_url: \"https://my-ckb-node.example.com/\"\n",
            ),
        )
        assertTrue(merged.contains("  operational_lag_tolerance: 20\n"))
        assertFalse(merged.contains("0x1653800"))
        assertFalse(merged.contains("testnet.ckbapp.dev"))
    }

    @Test
    fun fiberOverridesInsertNestedJitAndFiberKeysInsideFiberSection() {
        val overrides = RuntimeConfigOverrides(
            jitLspPubkey = RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY,
            jitMaxAmountShannons = "90000000000",
            jitMaxOpenFeeShannons = "1000000000",
            disableSyncNetworkGraph = true,
            disableBuiltInWatchtower = true,
            standaloneWatchtowerRpcUrl = "https://wt.example.com/",
            standaloneWatchtowerToken = "secret-bearer-token",
        )
        val merged = RuntimeConfigStore.applyOverridesToYaml(sampleAssetYaml, overrides)

        val rpcIndex = merged.indexOf("\nrpc:")
        assertTrue(rpcIndex > 0)
        val fiberSection = merged.substring(0, rpcIndex)

        assertEquals(0, countKey(fiberSection, "jit_lsp_pubkey"))
        assertEquals(0, countKey(fiberSection, "jit_max_amount"))
        assertEquals(0, countKey(fiberSection, "jit_max_open_fee"))
        assertEquals(1, countKey(fiberSection, "jit"))
        assertTrue(
            fiberSection.contains(
                "  jit:\n" +
                    "    lsp_pubkey: \"${RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY}\"\n" +
                    "    max_amount: 90000000000\n" +
                    "    max_open_fee: 1000000000",
            ),
        )
        assertTrue(fiberSection.contains("  sync_network_graph: false"))
        assertTrue(fiberSection.contains("  disable_built_in_watchtower: true"))
        assertTrue(
            fiberSection.contains("  standalone_watchtower_rpc_url: \"https://wt.example.com/\""),
        )
        assertTrue(
            fiberSection.contains("  standalone_watchtower_token: \"secret-bearer-token\""),
        )
    }

    @Test
    fun validationAcceptsValidPresetAndRejectsInvalidInputs() {
        val valid = RuntimeConfigStore.studioLspTestnetPreset(RuntimeConfigOverrides()).copy(
            standaloneWatchtowerRpcUrl = "https://wt.example.com/",
            standaloneWatchtowerToken = "token-123",
            peerFundingLivenessRpcUrl = "https://ckb.example.com/",
            historyStartBlock = "0x1653800",
        )
        assertNull(RuntimeConfigStore.validate(valid))

        assertNotNull(
            RuntimeConfigStore.validate(valid.copy(jitLspPubkey = "03abcd")),
        )
        assertNotNull(
            RuntimeConfigStore.validate(valid.copy(jitLspPubkey = "z".repeat(66))),
        )
        assertNotNull(
            RuntimeConfigStore.validate(valid.copy(jitMaxAmountShannons = "10.5")),
        )
        assertNotNull(
            RuntimeConfigStore.validate(valid.copy(operationalLagTolerance = "-1")),
        )
        assertNotNull(
            RuntimeConfigStore.validate(valid.copy(historyStartBlock = "12345")),
        )
        assertNotNull(
            RuntimeConfigStore.validate(valid.copy(standaloneWatchtowerRpcUrl = "ftp://wt.local")),
        )
        assertNotNull(
            RuntimeConfigStore.validate(valid.copy(standaloneWatchtowerToken = "line1\nline2")),
        )
    }

    @Test
    fun redactedSummaryNeverExposesWatchtowerToken() {
        val secret = "super-secret-watchtower-token-98765"
        val overrides = RuntimeConfigStore.studioLspTestnetPreset(RuntimeConfigOverrides()).copy(
            standaloneWatchtowerRpcUrl = "https://wt.example.com/",
            standaloneWatchtowerToken = secret,
        )
        val summary = RuntimeConfigStore.redactedSummary(overrides)
        assertFalse(summary.contains(secret))
        assertTrue(summary.contains("standalone_watchtower_token=<set (${secret.length} chars)>"))
        assertTrue(summary.contains("standalone_watchtower_rpc_url=https://wt.example.com/"))

        val unsetSummary = RuntimeConfigStore.redactedSummary(RuntimeConfigOverrides())
        assertTrue(unsetSummary.contains("standalone_watchtower_token=<unset>"))
    }

    @Test
    fun studioPresetConfiguresJitAndKeepsBuiltInWatchtowerEnabled() {
        val preset = RuntimeConfigStore.studioLspTestnetPreset(
            RuntimeConfigOverrides(
                standaloneWatchtowerRpcUrl = "https://custom-wt.example.com/",
                standaloneWatchtowerToken = "keep-me",
            ),
        )
        assertEquals(RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY, preset.jitLspPubkey)
        assertEquals("90000000000", preset.jitMaxAmountShannons)
        assertEquals("1000000000", preset.jitMaxOpenFeeShannons)
        assertEquals("20", preset.operationalLagTolerance)
        assertTrue(preset.disableSyncNetworkGraph)
        assertFalse(preset.disableBuiltInWatchtower)
        assertEquals("https://custom-wt.example.com/", preset.standaloneWatchtowerRpcUrl)
        assertEquals("keep-me", preset.standaloneWatchtowerToken)
    }

    @Test
    fun fiberOverridesReplaceBakedInNestedJitWithoutDuplicates() {
        val bakedInYaml = """
            fiber:
              listening_addr: "/ip4/0.0.0.0/tcp/8228"
              chain: testnet
              jit:
                lsp_pubkey: "${RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY}"
                max_amount: 90000000000
                max_open_fee: 1000000000
              sync_network_graph: false

            rpc:
              listening_addr: "127.0.0.1:8227"
        """.trimIndent() + "\n"

        val customPubkey = "02" + "ab".repeat(32)
        val merged = RuntimeConfigStore.applyOverridesToYaml(
            bakedInYaml,
            RuntimeConfigOverrides(
                jitLspPubkey = customPubkey,
                jitMaxAmountShannons = "50000000000",
                jitMaxOpenFeeShannons = "200000000",
                disableSyncNetworkGraph = true,
            ),
        )

        assertEquals(1, countKey(merged, "jit"))
        assertEquals(1, countNestedKey(merged, "lsp_pubkey"))
        assertEquals(1, countNestedKey(merged, "max_amount"))
        assertEquals(1, countNestedKey(merged, "max_open_fee"))
        assertEquals(1, countKey(merged, "sync_network_graph"))
        assertTrue(merged.contains("    lsp_pubkey: \"$customPubkey\"\n"))
        assertTrue(merged.contains("    max_amount: 50000000000\n"))
        assertTrue(merged.contains("    max_open_fee: 200000000\n"))
        assertFalse(merged.contains(RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY))
    }

    @Test
    fun overrideAndDisableStripLegacyFlatKeysAndNestedJitBlock() {
        val legacyYaml = """
            fiber:
              listening_addr: "/ip4/0.0.0.0/tcp/8228"
              bootnode_addrs:
                - "${RuntimeConfigStore.STUDIO_LSP_TESTNET_MULTIADDR}"
              chain: testnet
              jit_lsp_pubkey: "${RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY}"
              jit_max_amount: 990000000000
              jit_max_open_fee: 1000000000
              sync_network_graph: false

            rpc:
              listening_addr: "127.0.0.1:8227"
        """.trimIndent() + "\n"

        val migrated = RuntimeConfigStore.applyOverridesToYaml(
            legacyYaml,
            RuntimeConfigStore.studioLspTestnetPreset(RuntimeConfigOverrides()),
        )
        assertEquals(0, countKey(migrated, "jit_lsp_pubkey"))
        assertEquals(0, countKey(migrated, "jit_max_amount"))
        assertEquals(0, countKey(migrated, "jit_max_open_fee"))
        assertEquals(1, countKey(migrated, "jit"))
        assertTrue(migrated.contains("    max_amount: 90000000000\n"))
        assertTrue(migrated.contains("    max_open_fee: 1000000000\n"))

        val disabledOverrides = RuntimeConfigOverrides(disableJit = true)
        val disabledLegacy = RuntimeConfigStore.applyOverridesToYaml(legacyYaml, disabledOverrides)
        assertEquals(0, countKey(disabledLegacy, "jit_lsp_pubkey"))
        assertEquals(0, countKey(disabledLegacy, "jit_max_amount"))
        assertEquals(0, countKey(disabledLegacy, "jit_max_open_fee"))
        assertEquals(0, countKey(disabledLegacy, "jit"))

        val disabledNested = RuntimeConfigStore.applyOverridesToYaml(migrated, disabledOverrides)
        assertEquals(0, countKey(disabledNested, "jit"))
        assertEquals(0, countNestedKey(disabledNested, "lsp_pubkey"))
        assertEquals(0, countNestedKey(disabledNested, "max_amount"))
        assertEquals(0, countNestedKey(disabledNested, "max_open_fee"))
        assertTrue(disabledNested.contains(RuntimeConfigStore.STUDIO_LSP_TESTNET_MULTIADDR))
        assertTrue(disabledNested.contains("  chain: testnet\n"))
        assertTrue(disabledNested.contains("  sync_network_graph: false\n"))
        assertTrue(disabledNested.contains("\nrpc:\n  listening_addr: \"127.0.0.1:8227\""))
        assertTrue(RuntimeConfigStore.redactedSummary(disabledOverrides).contains("disable_jit=true"))

        val reenabled = RuntimeConfigStore.studioLspTestnetPreset(disabledOverrides)
        assertFalse(reenabled.disableJit)
        assertEquals(RuntimeConfigStore.STUDIO_LSP_TESTNET_PUBKEY, reenabled.jitLspPubkey)
        assertEquals("90000000000", reenabled.jitMaxAmountShannons)
    }

    private fun countKey(yaml: String, key: String): Int =
        yaml.lines().count { it.startsWith("  $key:") }

    private fun countNestedKey(yaml: String, key: String): Int =
        yaml.lines().count { it.startsWith("    $key:") }
}
