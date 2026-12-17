# M1 S7 Evidence Report — Live Phone 0-CKB JIT Receive & Watchtower Forwarding (Testnet)

**Date:** 2026-12-17  
**Pin:** `chukwuma619/fiber@7fb6b0a` (`v0.11.0-rc3-jit.3`), `chukwuma619/fiber-ffi@v0.0.4`, `chukwuma619/studio-lsp@5e966520`

## 1. Participants
| Role | Pubkey | Host / Network |
|---|---|---|
| Testnet Payer (`fnn` local Mac) | `03cf02cd8db0438a91f8fcfc3ba432ff800c9bfff75fcdec297bee0fc9df8f2e8a` | `127.0.0.1:8247` / `:8248` |
| Studio LSP (`studio-lsp` VPS) | `0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e` | `/ip4/89.167.51.39/tcp/8228/p2p/QmbR399QwPLJTfW8QE3LukD1f5aHZENqw6CkaT2AYhZZZS` |
| Standalone Watchtower (`studio-watchtower`) | `032a4f09afaa4406997fd58bf820dd67276230cc74ec1564686005dec40d6020c1` | `https://watchtower.backr.site` (Bearer auth, CKB wallet `ckt1qzda0cr08m85hc8jlnfp3zer7xulejywt49kt2rr0vthywaa50xwsqwul6p7wh4zkeeg467l9l4g4l6efwzltcgmsv06p` funded with `100,000` CKB) |
| Android Phone (`Vivo V2109`, 0 on-chain CKB) | `02d9fd7ab5c02b050e1d6089cb18e883d81a7e6dd69368104d9f15e14ce0bb274f` | `ckt1qzda0cr08m85hc8jlnfp3zer7xulejywt49kt2rr0vthywaa50xwsqvvtug292jg75j6792vummj5tqc2qkzdhqgt03hg` |

## 2. Payer -> Studio LSP Public Channel
- **Channel ID:** `0xe5ab30de4b49805c8aca276f031babde2c3520b6c850a42a8b0a6d5fd438086d`
- **Funding Outpoint:** `0xa4c0d581e8cc11f482653f32fd21404bcf12606d0a6e98e30794441561e7a80f:0`
- **Initial Capacity:** `2,000` CKB (Payer `1,900` CKB + LSP `900` CKB + reserves) -> after payment: Payer `1,740` CKB (`0x2883354c00`), LSP `1,060` CKB (`0x18ae17a400`)

## 3. Phone 0-CKB JIT Invoice & Settlement
- **Invoice Amount:** `150` CKB (`0x37e11d600` shannons)
- **JIT Open Fee Attr:** `10` CKB (`jit_open_fee: 0x3b9aca00`)
- **Trampoline Route Hint:** `0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e`
- **Payment Hash:** `0x8375c5b45b39456c3ca336f4213742994a6336d6fb49754f03bc8b2b14097305`
- **Payment Preimage:** `0x45a22f4346464da6692ecdc1b017868a3af8ef34343aa3f7a2dc8d63d640fbf8`
- **Status / Elapsed / Fee Paid:** `Success` in `155.24s`, total fee `10` CKB (`0x3b9aca00`)

## 4. JIT Private Channel & On-Chain Verification
- **Channel ID:** `0xe1a3fcd0ff0c9db2e24804e18559fc05983556cb2ec318e39cfd017183e8d3fc` (`is_public: false`, `state: ChannelReady`)
- **Funding Tx Hash:** `0x2309d1b2fcb737d974b0da4d27f10ec07e6390a7366100c7794ea80e3be9765f` (index `0`)
- **Confirmed Block:** `23420362` (`0x1655dca`, block hash `0xb12ab37af7d06a34078560b28a98e9fda02511fa28e7de7f663c977ab63b6055`)
- **Funding Cell Output[0]:** `1,250.0` CKB (`0x1d1a94a200`) locked by testnet `FundingLock` (`code_hash: 0x6c67887fe201ee0c7853f1682c0b77c0e6214044c156c7558269390a8afa6d7c`, `hash_type: type`, `20B` args `0x96fb6dbd07a36b50f82deb16316093de63072296`)
- **Post-Settlement Balances (on Studio LSP `list_channels`):**
  - Studio LSP `local_balance`: `900` CKB (`0x14f46b0400`)
  - Phone `remote_balance`: `150` CKB (`0x37e11d600`)
- **Phone On-Chain Balance (`get_cells_capacity` at block `23420379` / `0x1655ddb`):** `0` CKB (`0x0`) — proving 0-CKB reserve-sponsored JIT channel creation on Android.

## 5. Standalone Watchtower Forwarding (`https://watchtower.backr.site`)
Caddy access logs on `twine-vps` recorded **11 authenticated `HTTP/2.0 POST` -> `200 OK`** requests from the phone (`Authorization: REDACTED`) across the JIT open (`20:19:38 UTC`, 3 calls: `764`, `279`, `244` bytes) and `ChannelReady` + settlement (`20:21:46–20:21:48 UTC`, 8 calls: `660`, `696`, `1092`, `228`, `279`, `675`, `244`, `149` bytes), matching the phone `debug.log` sequence (`ChannelCreated` -> `RemoteTxComplete` -> `LocalCommitmentSigned`/`RemoteCommitmentSigned` -> `ChannelReady` -> `RevokeAndAckReceived` -> `PreimageCreated` -> `PreimageRemoved`).

## 6. Light-Client / Outbound RPC Audit Note (Item 11)
- `fiber-ffi` already emits `target: "fiber_ffi::ckb_rpc_audit"` structured logs in `src/ckb_light_client/rpc_router/{mod.rs,liveness.rs}` (distinguishing local light-client queries vs. `external_liveness_rpc` `get_live_cell` / `get_block_hash`).
- Currently `mobile/android` does not set `FIBER_FFI_LOG_FILE`, so Rust `tracing_subscriber::fmt()` writes to `stdout` (dropped on Android). Setting `FIBER_FFI_LOG_FILE` in Android `FiberRuntime.kt` before `nativePrepareCkb`/`nativeStart` will persist the full `fiber_ffi::ckb_rpc_audit` log to app storage for Item 11 inspection.
