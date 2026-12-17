# M1 S9 Evidence Report — Revoked-State Force-Close Caught by Standalone Watchtower While Phone Was Killed

**Date:** 2026-12-17  
**Phone:** Vivo `V2109` (`02d9fd7ab5c02b050e1d6089cb18e883d81a7e6dd69368104d9f15e14ce0bb274f`, shutdown `lock_arg`: `0x8c5f10a2aa48f525af154ce6f72a2c18502c26dc` / `ckt1qzda0cr08m85hc8jlnfp3zer7xulejywt49kt2rr0vthywaa50xwsqvvtug292jg75j6792vummj5tqc2qkzdhqgt03hg`)  
**Debug LSP:** Local `target/debug/fnn` (`v0.11.0-rc3`, `7fb6b0a`, pubkey `02a536d06529419f63616e4af659ab7459cd05424430031fc4610d81be3ad683d4`)  
**Standalone Watchtower:** `studio-watchtower` on `89.167.51.39` (`https://watchtower.backr.site`, wallet `lock_arg`: `0xdcfe83e75ea2b6728aebdf2fea8aff594b85f5e1`)

## 1. Test Setup & Watchtower Registration
1. Opened a `150` CKB 0-CKB JIT private channel (`0x2842d57dfed9cd751ece9da14d54fbd23ff6af00e28845e98e2be11c57ce6ab1`, funding tx `0xbb22a2aaedf8b83db2d82bf2324be70c7d2ae8c8968ca179132cb58a3effd05f:0`) between Debug LSP and the phone, settled in `125.21s` (`payment_hash`: `0xabd174f320397ead76f6f9ee8e52633fd64057b7afc5daec36fe681ad3fe06b0`), leaving `ChannelReady` (`local_balance: 900` CKB, `remote_balance: 150` CKB).
2. During open and settlement, the phone registered the channel and pushed revocation updates over HTTPS to `https://watchtower.backr.site` (Caddy logged `200 OK` responses through `21:29:45 UTC`).
3. Pre-revocation phone on-chain balance: `0x0` (`0` CKB) at testnet block `23,420,856` (`0x1655fb8`).

## 2. Offline Timeline (`pidof` Proof & Watchtower Broadcast)
| Time (UTC) | Event / Check | Evidence |
|---|---|---|
| `21:30:45` | `adb shell am force-stop com.ebube.fiberstudio` | Killed `PID 32554` |
| `21:30:47` | `adb shell pidof com.ebube.fiberstudio` | `<empty>` (phone process dead) |
| `~21:30:48` | Debug LSP `submit_commitment_transaction` (`channel_id: 0x2842d57d...`, `commitment_number: 0x1`) | Returned `0xc9cb8c46e256bc10b99a3d19d6775ed49bf7de09a5d89bc4553f06f113d96f71` |
| `21:31:09` | Monitor check ([`s9-pidof.log`](./evidence/s9-pidof.log)) | `pidof=<dead>`, `old_tx=committed`, `phone_balance=0x0` |
| `21:31:17.900937` | `studio-watchtower` (`watchtower/actor.rs:469`) | `WARN Found an old version commitment tx submitted by remote: 0xc9cb8c46e256bc10b99a3d19d6775ed49bf7de09a5d89bc4553f06f113d96f71` |
| `21:31:21.023878` | `studio-watchtower` (`watchtower/actor.rs:489`) | `INFO Revocation tx: ... sent, tx_hash: 0x9fc1b358d2c769cedc18e868b28bcffac737e19c3b56ce4ffe932f6b9724a3a0` (33s before phone UI was even reopened at `21:31:54Z`!) |

## 3. On-Chain Transaction Verification
- **Revoked Old Commitment Tx:** `0xc9cb8c46e256bc10b99a3d19d6775ed49bf7de09a5d89bc4553f06f113d96f71`
  - Status: `committed` at block `23,420,861` (`0x1655fbd`, hash `0xfbccdbdc33606332a8ea21a6226e99702776e6405f14522200137dde40a8062b`)
  - Input[0]: `0xbb22a2aaedf8b83db2d82bf2324be70c7d2ae8c8968ca179132cb58a3effd05f:0` (channel funding cell)
  - Output[0]: `1,249.99999543` CKB (`0x1d1a94a037`) locked under `CommitmentLock` (`0x740dee83f87c6f309824d8fd3fbdd3c8380ee6fc9acc90b1a748438afcdf81d8`)
- **Watchtower Penalty / Revocation Tx:** `0x9fc1b358d2c769cedc18e868b28bcffac737e19c3b56ce4ffe932f6b9724a3a0`
  - Status: `committed` at block `23,420,865` (`0x1655fc1`, hash `0x6f3081d44e4e0bb0c4b4866dd126042c328a3c909d07576eb018d1fba8122ef6`)
  - Input[0]: `0xc9cb8c46e256bc10b99a3d19d6775ed49bf7de09a5d89bc4553f06f113d96f71:0` (spent the revoked commitment cell)
  - Input[1]: `0xaca3ed2091b07bdb8dbf20f9f3a8753397cf6ce80b5c45f8004d705ce666dd4f:0` (`studio-watchtower` wallet cell paying `0.00000711` CKB miner fee)
  - Output[0]: `1,249.99999543` CKB (`0x1d1a94a037`) -> `code_hash: 0x9bd7e06f3ecf4be0f2fcd2188b23f1b9fcc88e5d4b65a8637b17723bbda3cce8`, `hash_type: type`, `args: 0x8c5f10a2aa48f525af154ce6f72a2c18502c26dc` (**exact match to phone wallet shutdown script**)
  - Output[1]: `99,999.99999289` CKB (`0x9184e729d39`) -> `studio-watchtower` change (`args: 0xdcfe83e75ea2b6728aebdf2fea8aff594b85f5e1`)
- **Post-Revocation Phone On-Chain Balance (`block 23,420,867` / `0x1655fc3`):** **`1,249.99999543` CKB** (`0x1d1a94a037`), up from `0` CKB (`0x0`).
