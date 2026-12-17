# M1 Android Debug Measurements

**Status: `COMPLETE (MEASURED ON DEVICE)`** (`V2109`, Android `13`, `Wi-Fi`; Cold Run 1 & 2, Warm Restart Run 1 & 2, storage after `ready` and after `fiber_start`, and RPC smoke checks all captured with millisecond timestamps from `files/debug.log`).

## Environment & Build Artifacts

| Field | Value |
| --- | --- |
| Device model | `V2109` (`adb shell getprop ro.product.model`) |
| Android version | `13` (`adb shell getprop ro.build.version.release`) |
| RAM | `3.6G` total (`adb shell free -h`: `3.6G` Mem, `3.0G` Swap) |
| Network (Wi-Fi or mobile data) | `Wi-Fi` |
| `fiber-ffi` pin SHA | `50512020ded5917cd7c7a6e53ab84e34adb75bd9` (`v0.0.1`; Fiber `commit_hash`: `76e4ccf 2026-12-16`) |
| `app-debug.apk` size | `52,289,219` bytes (`49.9 MiB`) |
| `libfiber_ffi.so` size (on disk, from artifact) | `63,399,016` bytes (`60.5 MiB`) |
| `lib/arm64-v8a/libfiber_ffi.so` size (in APK, stripped) | `44,679,240` bytes (`42.6 MiB`) |

## Pre-optimization Baseline (Unpinned `type_id`s from `0x125bae1`)

- With unpinned `type_id` cell deps and `history_start_block: "0x125bae1"` (`19,249,889`), `fiber_prepare_ckb` synced headers to testnet tip `23,411,542` and scanned `script_count: 4` (`19,364,000` at `02:01:13.470` -> `19,374,000` at `02:01:38.749` = `10,000` blocks in `25.279 s`, `~396 blocks/s`, projecting `~2.8 hours` for ~4.16M blocks).
- Live testnet query against `https://testnet.ckbapp.dev/` also showed the `RUSD` `type_id` cell (`0xed7d65b9...`) was created at block `0xdf2a60` (`14,625,376`), before `0x125bae1`, so `RUSD` resolution would have failed even after finishing the scan.
- Switching `FundingLock`, `CommitmentLock`, and `RUSD` in `assets/fiber_config.yml` to pinned testnet `cell_dep` outpoints with `trust_pinned_cell_deps: true` and `history_start_block: "0x1653800"` (`23,410,688`) reduced cold script scanning to `script_count: 1` and brought cold `ready` down to **1.5–2.3 minutes** (~5,550 blocks from `23,410,688` to tip `23,416,221`/`23,416,271`).

## Cold First Run (empty `files/fiber-data`, pinned `cell_dep`s, `history_start_block: "0x1653800"` / `23,410,688`)

### Run 1 (scanned `5,534` blocks: `23,410,688 -> 23,416,221`)

| Milestone | Elapsed from `fiber_prepare_ckb` / `fiber_start` | Raw callback / notes |
| --- | --- | --- |
| `initializing` | `+0.945 s` (`12:15:20.576` -> `12:15:21.521`) | `{"mode":"light_client","ready":false,"status":"initializing"}` |
| `wallet_birthday` | `+1.798 s` (`-> 12:15:22.374`) | `source: "configured"`, `history_start_block: 23410688` |
| `connecting` | `+2.944 s` (`-> 12:15:23.520`) | `0/4` peers; reached `3/4` peers with `tip_is_current: true` (`23416215`) at `+13.023 s` (`12:15:33.599`), waited for 4th peer until `+71.486 s` |
| `syncing_headers` | `Skipped` (tip already current while waiting for 4th peer) | Transitioned directly from `connecting` (`3/4` peers, tip `23416221`) to `syncing_scripts` once 4th peer joined |
| `syncing_scripts` | `+71.486 s` (`-> 12:16:32.062`) | `script_count: 1`, `slowest_script_block_number: 23410687 -> 23412000 (+117.086 s) -> 23414000 (+122.130 s)` toward tip `23416221` |
| `ready` | `+140.276 s` (`2m 20.3s`, `-> 12:17:40.852`) | `{"mode":"light_client","ready":true,"skipped":false,"status":"ready"}` (`68.790 s` spent in `syncing_scripts`) |
| `fiber_start` -> first successful `fiber_node_info` | `start -> OK` in `+4.130 s` (`12:18:30.327 -> 12:18:34.457`); `nodeInfo -> OK` at `+34.302 s` (`12:19:04.629`, manual tap delay) | `NetworkStarted` at `+4.164 s` (`pubkey: 03cf588a...023f`), both bootnodes connected by `+6.938 s`, `commit_hash: "76e4ccf 2026-12-16"`, `peers_count: 2`, `RUSD` UDT loaded |

### Run 2 (scanned `5,584` blocks: `23,410,688 -> 23,416,271`)

| Milestone | Elapsed from `fiber_prepare_ckb` / `fiber_start` | Raw callback / notes |
| --- | --- | --- |
| `initializing` | `+1.011 s` (`12:22:33.847` -> `12:22:34.858`) | `{"mode":"light_client","ready":false,"status":"initializing"}` |
| `wallet_birthday` | `+1.819 s` (`-> 12:22:35.666`) | `source: "configured"`, `history_start_block: 23410688` |
| `connecting` | `+2.762 s` (`-> 12:22:36.609`) | `0/4` peers |
| `syncing_headers` | `+7.799 s` (`-> 12:22:41.646`) | `4/4` peers connected, `tip_block_number: 0 -> 23416271` |
| `syncing_scripts` | `+16.370 s` (`-> 12:22:50.217`) | `script_count: 1`, `slowest_script_block_number: 23410687 -> 23413000 (+66.797 s) -> 23414000 (+71.839 s)` toward tip `23416271` |
| `ready` | `+87.968 s` (`1m 28.0s`, `-> 12:24:01.815`) | `{"mode":"light_client","ready":true,"skipped":false,"status":"ready"}` (`71.598 s` spent in `syncing_scripts`; idempotent repeat `prepare_ckb` at `12:25:18.019` returned `ready` in `+0.962 s`) |
| `fiber_start` -> first successful `fiber_node_info` | `start -> OK` in `+4.094 s` (`12:25:26.157 -> 12:25:30.251`); `nodeInfo -> OK` at `+6.331 s` (`12:25:32.488`) | `NetworkStarted` at `+4.097 s` (`pubkey: 02d9fd7a...274f`), both bootnodes connected by `+6.083 s`, `peers_count: 2` |

### RPC Smoke Checks (verified on `V2109`, pre-`debug.log` run)

| RPC | Result | Notes |
| --- | --- | --- |
| `nodeInfo` | `OK` (`02:25:26.178`) | `commit_hash: "76e4ccf 2026-12-16"`, `peers_count: 2`, `channel_count: 0`, `RUSD` UDT loaded |
| `ckbReadiness` | `OK` (`02:25:36.925`) | `indexed_block_number: 23411750`, `tip_block_number: 23411756`, `lag: 6`, `max_acceptable_lag: 0`, `ready: false` |
| `ckbBalance` | `ERROR (7)` (`02:25:51.569`) | `failed to query CKB wallet cells: ... script 0xa93d384dc96af34efb210c36f76d8be4d0149c84495c9f66ab4af037f6b398e8 has not been scanned to operational block 23411758` |
| `newInvoice` | `OK` (`02:25:58.833`) | Returned testnet invoice (`fibt1000000001p5ev6vks...`) |
| `listChannels` | `OK` (`02:26:10.385`) | `{"channels":[]}` |

## Warm Restart (Stop, `adb shell am force-stop com.ebube.fiberstudio`, reopen)

### Run 1 (persisted store, 1 block behind tip `23416240 -> 23416241`)

| Milestone | Elapsed from `fiber_prepare_ckb` / `fiber_start` | Raw callback / notes |
| --- | --- | --- |
| `initializing` | `+0.837 s` (`12:19:31.061` -> `12:19:31.898`) | `{"mode":"light_client","ready":false,"status":"initializing"}` |
| `wallet_birthday` | `+1.651 s` (`-> 12:19:32.712`) | `source: "persisted"`, `history_start_block: 23410688` |
| `connecting` | `+2.507 s` (`-> 12:19:33.568`) | `0/4` peers, `tip_block_number: 23416241`, `tip_is_current: true` (from persisted store) |
| `syncing_headers` | `Skipped` | Persisted chain tip `23416241` was already current |
| `syncing_scripts` | `+4.526 s` (`-> 12:19:35.587`) | `script_count: 1`, `slowest_script_block_number: 23416240`, `tip_block_number: 23416241` |
| `ready` | `+16.082 s` (`-> 12:19:47.143`) | `{"mode":"light_client","ready":true,"skipped":false,"status":"ready"}` |
| `fiber_start` -> first successful `fiber_node_info` | `start -> OK` in `+4.185 s` (`12:20:40.830 -> 12:20:45.015`); `nodeInfo -> OK` at `+7.364 s` (`12:20:48.194`) | Persisted pubkey preserved (`03cf588a...023f`), both bootnodes connected by `+6.357 s`, `peers_count: 2` |

### Run 2 (persisted store, 7 blocks behind tip `23416292 -> 23416299`)

| Milestone | Elapsed from `fiber_prepare_ckb` / `fiber_start` | Raw callback / notes |
| --- | --- | --- |
| `initializing` | `+0.814 s` (`12:25:55.300` -> `12:25:56.114`) | `{"mode":"light_client","ready":false,"status":"initializing"}` |
| `wallet_birthday` | `+1.652 s` (`-> 12:25:56.952`) | `source: "persisted"`, `history_start_block: 23410688` |
| `connecting` | `+2.711 s` (`-> 12:25:58.011`) | `0/4` peers, `tip_block_number: 23416299`, `tip_is_current: true` |
| `syncing_headers` | `Skipped` | Persisted chain tip `23416299` was already current |
| `syncing_scripts` | `+4.730 s` (`-> 12:26:00.030`) | `script_count: 1`, `slowest_script_block_number: 23416292`, `tip_block_number: 23416299` |
| `ready` | `+19.358 s` (`-> 12:26:14.658`) | `{"mode":"light_client","ready":true,"skipped":false,"status":"ready"}` |
| `fiber_start` -> first successful `fiber_node_info` | `start -> OK` in `+4.163 s` (`12:26:50.813 -> 12:26:54.976`); `nodeInfo -> OK` at `+5.894 s` (`12:26:56.707`) | Persisted pubkey preserved (`02d9fd7a...274f`), both bootnodes connected by `+6.155 s` |

## Storage (`files/fiber-data`)

Command run on device (quoted so host `zsh` does not expand `*`):

```sh
adb shell "run-as com.ebube.fiberstudio sh -c 'du -sh files/fiber-data files/fiber-data/*'"
```

### After `ready`

- **Cold Run 1:**
  - Total `files/fiber-data`: **`3.7M`**
  - Subfolders (`du -sh files/fiber-data/*`):
    - `files/fiber-data/ckb-light-client`: **`3.7M`** (SQLite light client store + network metadata)
    - `files/fiber-data/ckb`: **`12K`** (funding key + `wallet-birthday.json`)
- **Cold Run 2:**
  - Total `files/fiber-data`: **`2.4M`–`2.7M`** (measured twice as light client synced)
  - Subfolders (`du -sh files/fiber-data/*`):
    - `files/fiber-data/ckb-light-client`: **`2.4M`–`2.7M`**
    - `files/fiber-data/ckb`: **`12K`**

### After `fiber_start`

- Total `files/fiber-data`: **`6.2M`**
- Subfolders (`du -sh files/fiber-data/*`):
  - `files/fiber-data/ckb-light-client`: **`6.0M`** (SQLite light client store + network metadata)
  - `files/fiber-data/fiber`: **`222K`** (`fnn` SQLite store)
  - `files/fiber-data/ckb`: **`12K`** (funding key + `wallet-birthday.json`)

## Crashes, ANRs, or Failed Callbacks

- **Zero crashes or ANRs** during cold sync, `fiber_start`, RPC smoke checks, or warm restart across all runs.
- **Defects & findings observed during device testing:**
  1. **`cancelPrepareCkb` deadlock (fixed in `FiberRuntime.kt` / `FiberNodeService.kt` / `MainActivity.kt`):** Tapping `Cancel` during `syncing_scripts` deadlocked because `FiberRuntime.cancelPrepareCkb()` and `handleCkbPrepareUpdate()` both held `@Synchronized` on `FiberRuntime` while Rust `cancel_embedded_ckb_preparation()` called `thread.join()`. Fixed by replacing `@Synchronized` with a narrow `stateLock` never held across JNI calls and routing cancel through `FiberNodeService`.
  2. **`ckbBalance` transient `NotReady` error `(7)` under `operational_lag_tolerance: 0`:** Observed at `02:25:36`–`02:25:51` when the light client indexer temporarily lagged 6–8 blocks behind tip (`23411750` vs `23411756`/`23411758`). Not a crash; indicates mobile configs should consider a small non-zero `operational_lag_tolerance` or retry UX when querying balance.
  3. **Vivo FuntouchOS `logcat` filtering:** On `V2109`, `Log.i` lines were suppressed from `adb logcat`; `MainActivity.appendLog()` was updated to also write `files/debug.log` and mirror via `Log.e("FiberDebug", ...)` so callback timestamps are captured losslessly.
