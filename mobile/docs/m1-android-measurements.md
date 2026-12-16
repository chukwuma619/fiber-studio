# M1 Android Debug Measurements

**Status: `NOT MEASURED`** (no physical arm64 Android device was attached via `adb` during implementation; only build artifacts below were measured locally).

## Environment & Build Artifacts

| Field | Value |
| --- | --- |
| Device model | `NOT MEASURED` |
| Android version | `NOT MEASURED` |
| RAM | `NOT MEASURED` |
| Network (Wi-Fi or mobile data) | `NOT MEASURED` |
| `fiber-ffi` pin SHA | `50512020ded5917cd7c7a6e53ab84e34adb75bd9` |
| `app-debug.apk` size | `52,258,171` bytes (`50M` / `49.8 MiB`) |
| `libfiber_ffi.so` size (on disk, from artifact) | `63,399,016` bytes (`60M` / `60.5 MiB`) |
| `lib/arm64-v8a/libfiber_ffi.so` size (in APK, stripped) | `44,679,240` bytes (`42.6 MiB`) |

## Cold First Run (empty `files/fiber-data`)

### Run 1

| Milestone | Elapsed from `fiber_prepare_ckb` / `fiber_start` | Raw callback / notes |
| --- | --- | --- |
| `initializing` | `NOT MEASURED` | `NOT MEASURED` |
| `wallet_birthday` | `NOT MEASURED` | `NOT MEASURED` |
| `connecting` | `NOT MEASURED` | `NOT MEASURED` |
| `syncing_headers` | `NOT MEASURED` | `NOT MEASURED` |
| `syncing_scripts` | `NOT MEASURED` | `NOT MEASURED` |
| `ready` | `NOT MEASURED` | `NOT MEASURED` |
| `fiber_start` -> first successful `fiber_node_info` | `NOT MEASURED` | `NOT MEASURED` |

### Run 2

| Milestone | Elapsed from `fiber_prepare_ckb` / `fiber_start` | Raw callback / notes |
| --- | --- | --- |
| `initializing` | `NOT MEASURED` | `NOT MEASURED` |
| `wallet_birthday` | `NOT MEASURED` | `NOT MEASURED` |
| `connecting` | `NOT MEASURED` | `NOT MEASURED` |
| `syncing_headers` | `NOT MEASURED` | `NOT MEASURED` |
| `syncing_scripts` | `NOT MEASURED` | `NOT MEASURED` |
| `ready` | `NOT MEASURED` | `NOT MEASURED` |
| `fiber_start` -> first successful `fiber_node_info` | `NOT MEASURED` | `NOT MEASURED` |

## Warm Restart (Stop, kill app, reopen)

### Run 1

| Milestone | Elapsed from `fiber_prepare_ckb` / `fiber_start` | Raw callback / notes |
| --- | --- | --- |
| `initializing` | `NOT MEASURED` | `NOT MEASURED` |
| `wallet_birthday` | `NOT MEASURED` | `NOT MEASURED` |
| `connecting` | `NOT MEASURED` | `NOT MEASURED` |
| `syncing_headers` | `NOT MEASURED` | `NOT MEASURED` |
| `syncing_scripts` | `NOT MEASURED` | `NOT MEASURED` |
| `ready` | `NOT MEASURED` | `NOT MEASURED` |
| `fiber_start` -> first successful `fiber_node_info` | `NOT MEASURED` | `NOT MEASURED` |

### Run 2

| Milestone | Elapsed from `fiber_prepare_ckb` / `fiber_start` | Raw callback / notes |
| --- | --- | --- |
| `initializing` | `NOT MEASURED` | `NOT MEASURED` |
| `wallet_birthday` | `NOT MEASURED` | `NOT MEASURED` |
| `connecting` | `NOT MEASURED` | `NOT MEASURED` |
| `syncing_headers` | `NOT MEASURED` | `NOT MEASURED` |
| `syncing_scripts` | `NOT MEASURED` | `NOT MEASURED` |
| `ready` | `NOT MEASURED` | `NOT MEASURED` |
| `fiber_start` -> first successful `fiber_node_info` | `NOT MEASURED` | `NOT MEASURED` |

## Storage (`files/fiber-data`)

Commands to run on device:

```sh
adb shell run-as com.ebube.fiberstudio du -sh files/fiber-data
adb shell run-as com.ebube.fiberstudio du -sh files/fiber-data/*
```

### After `ready`

- Total `files/fiber-data`: `NOT MEASURED`
- Subfolders (`du -sh files/fiber-data/*`): `NOT MEASURED`
- Light client subfolder vs `fnn` store subfolder (fill in from observed paths): `NOT MEASURED`

### After `fiber_start`

- Total `files/fiber-data`: `NOT MEASURED`
- Subfolders (`du -sh files/fiber-data/*`): `NOT MEASURED`
- Light client subfolder vs `fnn` store subfolder (fill in from observed paths): `NOT MEASURED`

## Crashes, ANRs, or Failed Callbacks

`NOT MEASURED` (attach `adb logcat` excerpts if any occur on device).
