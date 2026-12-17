# M1 S8 Evidence Report — Force-Stop, Restart, Reconnect & Phone Outbound Payment (Testnet)

**Date:** 2026-12-17  
**Device:** Vivo `V2109` (`com.ebube.fiberstudio`)

## 1. Kill & Restart Lifecycle
| Event | Timestamp | Evidence |
|---|---|---|
| Force-stop (`adb shell am force-stop com.ebube.fiberstudio`) | `2026-12-17T20:57:45Z` | Prior PID `24344` killed; `adb shell pidof com.ebube.fiberstudio` returned empty after 2s |
| Relaunch (`adb shell am start -n com.ebube.fiberstudio/.MainActivity`) | `2026-12-17T20:58:00Z` | New PID `30132`; `debug.log` `[21:57:59.327] --- session opened ---` |
| Light-client prepare & ready | `21:58:13.985` -> `21:58:45.750` | Light client resumed from `history_start_block: 23410688` (`ready=true` in ~31.8s) |
| Node start & auto-reconnect | `21:58:51.361` -> `21:58:59.775` | `NetworkStarted`, `PeerConnected` to Studio LSP (`/ip4/89.167.51.39/tcp/8228/p2p/QmbR399QwPLJTfW8QE3LukD1f5aHZENqw6CkaT2AYhZZZS`) without manual `connectPeer`, `ChannelOnline`, `ChannelReady` on `0xe1a3fcd0ff0c9db2e24804e18559fc05983556cb2ec318e39cfd017183e8d3fc` |

## 2. Outbound Trampoline Payment (Phone -> Studio LSP -> Mac Node)
- **Payment Hash:** `0x9bbb7e940b1443e263616d553319fff0e9e27c29031dea8be97c8f846200a31d`
- **Invoice Amount:** `25` CKB (`0x9502f900` shannons)
- **Trampoline Fee Charged:** `0.125` CKB (`0xbebc20` = `12,500,000` shannons)
- **Mac `get_invoice` Status:** `Paid`
- **Settlement Speed:** Phone `sendPayment` at `22:06:00.353` -> `PreimageRemoved` at `22:06:03.600` (~3.25 seconds end-to-end)

## 3. Channel Balances (Before -> After S8)
| Channel | Side | Before S8 | After S8 | Delta |
|---|---|---|---|---|
| Phone <-> Studio LSP (`0xe1a3fcd0...`) | Phone (`remote_balance` on LSP) | `150.0` CKB (`0x37e11d600`) | `124.875` CKB (`0x2e85020e0`) | `-25.125` CKB (`25` + `0.125` fee) |
| Phone <-> Studio LSP (`0xe1a3fcd0...`) | Studio LSP (`local_balance`) | `900.0` CKB (`0x14f46b0400`) | `925.125` CKB (`0x158a2cb920`) | `+25.125` CKB |
| Studio LSP <-> Mac (`0xe5ab30de...`) | Studio LSP (`local_balance`) | `1,060.0` CKB (`0x18ae17a400`) | `1,035.0` CKB (`0x181914ab00`) | `-25.0` CKB |
| Studio LSP <-> Mac (`0xe5ab30de...`) | Mac (`local_balance`) | `1,740.0` CKB (`0x2883354c00`) | `1,765.0` CKB (`0x2918384500`) | `+25.0` CKB |

## 4. Watchtower Consistency (`https://watchtower.backr.site`)
- On reconnect (`20:58:59 UTC`): 4 authenticated `HTTP/2.0 POST -> 200` sync/update calls (`764`, `675`, `279`, `244` bytes).
- During the `25` CKB payment (`21:06:01–21:06:03 UTC`): 8 authenticated `HTTP/2.0 POST -> 200` calls (`694`, `1090`, `661`, `229`, `245`, `280`, `676`, `149` bytes) matching `LocalCommitmentSigned` / `RevokeAndAckReceived` / `PreimageCreated` / `PreimageRemoved` in phone `debug.log`, with zero failed calls.
