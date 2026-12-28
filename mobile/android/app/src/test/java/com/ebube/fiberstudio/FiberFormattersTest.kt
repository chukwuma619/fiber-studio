package com.ebube.fiberstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class FiberFormattersTest {
    @Test
    fun shannonsHexFormatsToReadableCkb() {
        assertEquals("0 CKB", FiberFormatters.shannonsHexToCkbString("0x0"))
        assertEquals("150 CKB", FiberFormatters.shannonsHexToCkbString("0x37e11d600"))
        assertEquals("0.125 CKB", FiberFormatters.shannonsHexToCkbString("0xbebc20"))
        assertEquals("25.125 CKB", FiberFormatters.shannonsHexToCkbString("0x95c1b520"))
        assertEquals("0 CKB", FiberFormatters.shannonsHexToCkbString(null))
        assertEquals("0 CKB", FiberFormatters.shannonsHexToCkbString("not-hex"))
    }

    @Test
    fun parsePrepareProgressTracksStagesAndDeterminateScanPercent() {
        val birthday = FiberFormatters.parsePrepareProgress(
            0,
            """{"status":"wallet_birthday","history_start_block":23410000,"source":"configured"}""",
            null,
        )
        assertEquals("wallet_birthday", birthday.status)
        assertEquals(23410000L, birthday.historyStartBlock)
        assertEquals(5, birthday.percent)

        val connecting = FiberFormatters.parsePrepareProgress(
            0,
            """{"status":"connecting","connected_peers":3,"required_peers":4,"tip_block_number":23411000}""",
            birthday.historyStartBlock,
        )
        assertTrue(connecting.title.contains("3/4"))
        assertNotNull(connecting.percent)

        val scanning = FiberFormatters.parsePrepareProgress(
            0,
            """{"status":"syncing_scripts","tip_block_number":23411000,"slowest_script_block_number":23410500,"script_count":1}""",
            birthday.historyStartBlock,
        )
        assertEquals("syncing_scripts", scanning.status)
        assertEquals(67, scanning.percent)
        assertTrue(scanning.title.contains("67%"))

        val ready = FiberFormatters.parsePrepareProgress(
            0,
            """{"mode":"light_client","ready":true,"skipped":false,"status":"ready"}""",
            birthday.historyStartBlock,
        )
        assertEquals(100, ready.percent)
        assertEquals("Light client synced", ready.title)

        val failed = FiberFormatters.parsePrepareProgress(
            3,
            """{"status":"failed","error":"peer timeout"}""",
            birthday.historyStartBlock,
        )
        assertEquals("failed", failed.status)
        assertEquals("peer timeout", failed.detail)
        assertNull(failed.percent)
    }

    @Test
    fun parseNodeInfoAndBalanceAndReadiness() {
        val node = FiberFormatters.parseNodeInfo(
            """
            {
              "version": "0.11.0",
              "commit_hash": "76e4ccf 2026-12-16",
              "pubkey": "02d9fd7ab5c02b050e1d6089cb18e883d81a7e6dd69368104d9f15e14ce0bb274f",
              "peers_count": "0x2",
              "channel_count": "0x1",
              "pending_channel_count": "0x0"
            }
            """.trimIndent(),
        )
        assertNotNull(node)
        assertEquals(2L, node?.peersCount)
        assertEquals(1L, node?.channelCount)
        assertEquals(0L, node?.pendingChannelCount)

        val balance = FiberFormatters.parseCkbBalance(
            """
            {
              "ready": true,
              "cell_count": 2,
              "capacity_shannons": "0x4a817c800",
              "capacity_ckb": "200.00000000",
              "lag": 4
            }
            """.trimIndent(),
        )
        assertNotNull(balance)
        assertEquals("200 CKB", balance?.capacityCkb)
        assertEquals(BigInteger("20000000000"), balance?.capacityShannons)
        assertEquals(2L, balance?.cellCount)
        assertTrue(balance?.ready == true)

        val balanceFromCkbOnly = FiberFormatters.parseCkbBalance(
            """
            {
              "ready": true,
              "cell_count": 1,
              "capacity_ckb": "123.45"
            }
            """.trimIndent(),
        )
        assertNotNull(balanceFromCkbOnly)
        assertEquals("123.45 CKB", balanceFromCkbOnly?.capacityCkb)
        assertEquals(BigInteger("12345000000"), balanceFromCkbOnly?.capacityShannons)

        val readiness = FiberFormatters.parseCkbReadiness(
            """
            {
              "ready": false,
              "tip_block_number": 23411756,
              "indexed_block_number": 23411750,
              "lag": 6,
              "max_acceptable_lag": 20,
              "reason": "syncing"
            }
            """.trimIndent(),
        )
        assertNotNull(readiness)
        assertFalse(readiness?.ready == true)
        assertEquals(6L, readiness?.lag)
        assertEquals(20L, readiness?.maxLag)
    }

    @Test
    fun parseChannelsPeersAndPayments() {
        val channels = FiberFormatters.parseChannels(
            """
            {
              "channels": [
                {
                  "channel_id": "0xe1a3fcd0ff0c9db2e24804e18559fc05983556cb2ec318e39cfd017183e8d3fc",
                  "pubkey": "0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e",
                  "is_public": false,
                  "enabled": true,
                  "state": {"state_name": "ChannelReady"},
                  "local_balance": "0x2e85020e0",
                  "remote_balance": "0x158a2cb920"
                }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(1, channels.size)
        assertEquals("ChannelReady", channels[0].stateName)
        assertEquals("124.875 CKB", channels[0].localCkb)
        assertEquals("925.125 CKB", channels[0].remoteCkb)
        assertEquals(BigInteger("12487500000"), channels[0].localShannons)

        val peers = FiberFormatters.parsePeers(
            """
            {
              "peers": [
                {
                  "pubkey": "0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e",
                  "address": "/ip4/89.167.51.39/tcp/8228/p2p/QmbR399QwPLJTfW8QE3LukD1f5aHZENqw6CkaT2AYhZZZS"
                }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(1, peers.size)
        assertTrue(peers[0].address.contains("89.167.51.39"))

        val payments = FiberFormatters.parsePayments(
            """
            {
              "payments": [
                {
                  "payment_hash": "0x9bbb7e940b1443e263616d553319fff0e9e27c29031dea8be97c8f846200a31d",
                  "status": "Success",
                  "fee": "0xbebc20",
                  "created_at": 1766000000000
                }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(1, payments.size)
        assertEquals("Success", payments[0].status)
        assertEquals("0.125 CKB", payments[0].feeCkb)
        assertNull(payments[0].failedError)
    }
}
