# Fiber Studio Mobile — M1 Reports & Evidence

Collected M1 verification reports, device measurements, and sanitized logs for the Android testnet POC (`chukwuma619/fiber`, `chukwuma619/fiber-ffi`, `chukwuma619/studio-lsp`, `chukwuma619/fiber-studio`).

| M1 Item | Topic | Report / Artifact |
|---|---|---|
| Item 4 | Zero-CKB desktop first JIT receive (unsponsored failure vs. sponsored success) | [m1-item4-zero-ckb-jit-report.md](./m1-item4-zero-ckb-jit-report.md) |
| Item 5 | Stock upstream `fnn` (`ee646fd5`, `v0.11.0-rc2`) vs. fork `parse_invoice` on `JitOpenFee` | [m1-item5-stock-invoice-decode.md](./m1-item5-stock-invoice-decode.md) |
| Item 6 | Mainnet `CommitmentLock` script SHA-256 verification | [verify-mainnet-commitment-lock.py](../scripts/verify-mainnet-commitment-lock.py) |
| Item 9 | Android gateway sync times, storage footprint, and RPC smoke checks (`V2109`) | [m1-android-measurements.md](./m1-android-measurements.md) |
| Item 10 (S7) | Live phone 0-CKB JIT receive on testnet (`150` CKB via Studio LSP) | [m1-s7-phone-jit-receive-report.md](./m1-s7-phone-jit-receive-report.md) |
| Item 11 | Embedded CKB light-client vs. external `peer_funding_liveness_rpc_url` audit | [m1-item11-outbound-rpc-audit.md](./m1-item11-outbound-rpc-audit.md) ([raw log](./evidence/item11-audit-raw.log)) |
| Item 12 | Local standalone watchtower Bearer auth & offline retry-queue drain check | [m1-local-watchtower-check.md](./m1-local-watchtower-check.md) |
| Item 13 (S8) | Force-stop, relaunch, auto-reconnect, and outbound `25` CKB payment from phone | [m1-s8-kill-restart-pay-report.md](./m1-s8-kill-restart-pay-report.md) |
| Item 14 (S9) | Revoked commitment force-close caught & swept by watchtower while phone killed | [m1-s9-revoked-force-close-report.md](./m1-s9-revoked-force-close-report.md) ([pidof log](./evidence/s9-pidof.log)) |
