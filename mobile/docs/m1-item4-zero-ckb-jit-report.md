# M1 Item 4: Desktop 0-CKB First JIT Receive (Unsponsored vs. Sponsored)

- **Date:** 2026-12-17
- **Binary:** `target/release/fnn` (`v0.11.0-rc3-jit.2` / `b36e7bf8`, SHA-256 `3a61c9d523166f7e199b0f0d6fb2a8df273c88ecd6eb7d882a0f1dbd39111280`)
- **Chain:** Local CKB `0.201.0` devnet (`http://127.0.0.1:8114`)
- **Nodes:**
  - **Payer:** `02a64b8993f33b2ebd37a4de1c9441f491291a4e779da8e519bcfb7c1f3f56c9c0` (public 5,000 CKB channel to LSP: `0x147d590219e39d5e518abe8a450c9541aa44579c506877b9224b202591bc2a7e`)
  - **LSP:** `02bcbd0e0d811d13363af1e5998f56e74e6aab8a7aa44005e1ce7d696a4d3f10f6` (`jit_open_fee = 1_000_000_000` = 10 CKB, `jit_min_amount = 10_000_000_000` = 100 CKB, `jit_max_funding = 1_000_000_000_000` = 10,000 CKB)
  - **Receiver (fresh key, 0 CKB):** `0342385674c62b8da641b4e2342024949f62ba7fc131fe6957044b59490d1826d5`
- **Receiver on-chain balance (`get_cells_capacity` on `default_funding_lock_script`):**
  - Before Case A: `0x0` (`0` shannons)
  - After Case B: `0x0` (`0` shannons)

---

## Case A: Unsponsored (`jit_sponsor_receiver_reserve: false`) — Expected Failure

- **Payment Hash:** `0x7b5ba49f5624d8d86f0fe2104ed6fa69a71d5f1c8ba1b459db423c120ff6b050`
- **Invoice Amount:** `10_000_000_000` shannons (100 CKB) + `jit_open_fee = 0x3b9aca00` (10 CKB)
- **Payer `get_payment` Result:**
  - `status`: `"Failed"`
  - `failed_error`: `"TemporaryNodeFailure"`
  - `fee`: `"0x0"`
- **Receiver Log (`receiver_case_a.log`):**
  ```text
  2026-12-17T16:09:12.398887Z DEBUG fnn::ckb::funding::funding_tx: Funding tx capacity balancing failed: BalanceCapacity(CapacityNotEnough("need more capacity, value=100.0"))
  2026-12-17T16:09:12.398967Z ERROR fnn::fiber::network: Failed to fund channel (attempt 1/5): Failed to build CKB tx: balance capacity error: `capacity not enough: `need more capacity, value=100.0``
  ```
- **LSP Log (`lsp_case_a.log`):**
  ```text
  2026-12-17T16:09:12.399613Z DEBUG fnn::fiber::channel: ChannelActor stopped: Hash256(0xcfb99df2172c367548bb80a8a79cad964740e3e6efb505304d052e88dcd44f0a) with reason: AbortFundingWithDetail("[Channel Hash256(0xcfb99df2172c367548bb80a8a79cad964740e3e6efb505304d052e88dcd44f0a)] Received TxAbort from peer during state CollaboratingFundingTx(CollaboratingFundingTxFlags(AWAITING_REMOTE_TX_COLLABORATION_MSG)): Funding failed")
  ```

---

## Case B: Sponsored (`jit_sponsor_receiver_reserve: true` with allowlist + global budget) — Success

- **LSP Sponsor Config:**
  - `jit_sponsor_receiver_reserve: true`
  - `jit_sponsor_allowed_peers: ["0342385674c62b8da641b4e2342024949f62ba7fc131fe6957044b59490d1826d5"]`
  - `jit_sponsor_max_total_ckb: 50000000000` (500 CKB)
- **Payment Hash:** `0x8a0774cd148f8f7f64bcd6d879ee38cccb9c84ed9df486d4df7b2671a18890db`
- **Preimage:** `0xb23ae8cf49dc5abc2d9e209c2284cf2e8692bd4e747fe403e93838b7bb9a73b7`
- **Payer `get_payment` Result:**
  - `status`: `"Success"`
  - `fee`: `"0x3b9aca00"` (`1_000_000_000` shannons = `10` CKB)
- **Private JIT Channel (Receiver `list_channels`):**
  - `channel_id`: `0xefbaa3423fbe8c308f4b45586301c8045bcf9612cd1f16a40f110196c3030f27`
  - `is_public`: `false`
  - `is_acceptor`: `true`
  - `state`: `ChannelReady`
  - `channel_outpoint`: `0xb4ddbb26939879fa9df7f45339f0c278491b50b22fc52a5ed9a06c1f4d04d0d700000000` (funding tx `0xb4ddbb26939879fa9df7f45339f0c278491b50b22fc52a5ed9a06c1f4d04d0d7`, index `0`)
  - `local_balance`: `0x2540be400` (`10_000_000_000` shannons = `100` CKB)
  - `remote_balance`: `0x0`
