# M1 Item 11 — Outbound CKB RPC & Light-Client Audit Report

**Date:** 2026-12-17  
**Device:** Vivo `V2109` (`com.ebube.fiberstudio`, `fiber-ffi v0.0.4`)  
**Log source:** `/data/user/0/com.ebube.fiberstudio/files/fiber_ffi.log` (`FIBER_FFI_LOG_FILE`, raw capture in [item11-audit-raw.log](./evidence/item11-audit-raw.log))

## 1. Call Breakdown (`73` total `fiber_ffi::ckb_rpc_audit` events)
| Source | RPC Method | Status | Count |
|---|---|---|---:|
| `light_client` (embedded local SQLite/P2P store) | `get_tip_block_number` | `ok` | `28` |
| `light_client` | `get_transaction` | `ok` | `28` |
| `light_client` | `get_transaction` | `error` | `2` |
| `light_client` | `get_live_cell` | `ok` | `4` |
| `light_client` | `get_transactions` | `ok` | `2` |
| `light_client` | `get_header` | `ok` | `1` |
| `light_client` | `send_transaction` | `ok` | `1` |
| `light_client` | `send_transaction` | `error` | `1` |
| `external_liveness_rpc` (`https://testnet.ckbapp.dev/`) | `get_block_hash` | `ok` | `1` |
| `external_liveness_rpc` (`https://testnet.ckbapp.dev/`) | `get_live_cell` | `live` | `5` |

## 2. Verification Summary
- **`67 / 73` (`91.8%`)** of CKB JSON-RPC calls from `fnn` (including all `get_transaction`, `get_transactions`, `get_header`, `get_tip_block_number`, tracked `get_live_cell`, and `send_transaction`) were served locally by the embedded `ckb-light-client` gateway without touching any external CKB full node.
- **`6 / 73`** calls went to `peer_funding_liveness_rpc_url` (`https://testnet.ckbapp.dev/`): `1` genesis chain-check (`get_block_hash`) and `5` live/dead liveness checks (`get_live_cell`, returning `status=live`) for the LSP's untracked peer funding inputs during the JIT channel open.
- No transaction bodies or balance queries were sent to the external RPC.

## 3. External RPC Audit Log Excerpt (`external_liveness_rpc`)
```text
2026-12-17T21:27:55.885314Z  INFO fiber_ffi::ckb_rpc_audit: outbound CKB RPC call source="external_liveness_rpc" endpoint=https://testnet.ckbapp.dev/ method="get_block_hash" params_hash=283b3f630aebe972af65a4a265e67c00b37f149c367ec044aa0029994ed17268 timestamp_ms=1797542873933 elapsed_ms=1951 status="ok"
2026-12-17T21:27:56.976918Z  INFO fiber_ffi::ckb_rpc_audit: outbound CKB RPC call source="external_liveness_rpc" endpoint=https://testnet.ckbapp.dev/ method="get_live_cell" params_hash=2494dbfc1dc68dd303cc4d80592afd8a4d151b44841eb1c7fdd441587d3dbdb5 timestamp_ms=1797542875939 elapsed_ms=1036 status=live
2026-12-17T21:27:58.138436Z  INFO fiber_ffi::ckb_rpc_audit: outbound CKB RPC call source="external_liveness_rpc" endpoint=https://testnet.ckbapp.dev/ method="get_live_cell" params_hash=2494dbfc1dc68dd303cc4d80592afd8a4d151b44841eb1c7fdd441587d3dbdb5 timestamp_ms=1797542877280 elapsed_ms=857 status=live
2026-12-17T21:28:04.035542Z  INFO fiber_ffi::ckb_rpc_audit: outbound CKB RPC call source="external_liveness_rpc" endpoint=https://testnet.ckbapp.dev/ method="get_live_cell" params_hash=2494dbfc1dc68dd303cc4d80592afd8a4d151b44841eb1c7fdd441587d3dbdb5 timestamp_ms=1797542883190 elapsed_ms=845 status=live
2026-12-17T21:28:08.241411Z  INFO fiber_ffi::ckb_rpc_audit: outbound CKB RPC call source="external_liveness_rpc" endpoint=https://testnet.ckbapp.dev/ method="get_live_cell" params_hash=2494dbfc1dc68dd303cc4d80592afd8a4d151b44841eb1c7fdd441587d3dbdb5 timestamp_ms=1797542886401 elapsed_ms=1839 status=live
2026-12-17T21:28:08.464406Z  INFO fiber_ffi::ckb_rpc_audit: outbound CKB RPC call source="external_liveness_rpc" endpoint=https://testnet.ckbapp.dev/ method="get_live_cell" params_hash=2494dbfc1dc68dd303cc4d80592afd8a4d151b44841eb1c7fdd441587d3dbdb5 timestamp_ms=1797542887446 elapsed_ms=1018 status=live
```
