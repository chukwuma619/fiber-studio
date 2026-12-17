# Local Standalone Watchtower Forwarding Check (`V2109` -> local `fnn`)

- **Date:** 2026-12-17
- **Phone:** Vivo `V2109` (`com.ebube.fiberstudio`, `fiber-ffi v0.0.2` / `76e4ccf`)
- **Local watchtower binary:** `fnn Fiber v0.11.0-rc3 (76e4ccf 2026-12-16)` (`v0.11.0-rc3-jit.1`) with `rpc.enabled_modules: [watchtower]` on `127.0.0.1:18257`
- **Bearer proxy:** `127.0.0.1:18258 -> 127.0.0.1:18257`, forwarded to `V2109` via `adb reverse tcp:18258 tcp:18258`

## Phone Config Overrides (`V2109`)

```text
jit_lsp_pubkey=0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e
jit_max_amount=990000000000
jit_max_open_fee=1000000000
sync_network_graph=false
disable_built_in_watchtower=true
standalone_watchtower_rpc_url=http://127.0.0.1:18258
standalone_watchtower_token=<set (24 chars)>
operational_lag_tolerance=20
```

## Proxy Log (`=== READY FOR PHONE V2109 ===` onward)

```text
[13:42:34.040] auth=OK method=create_preimage upstream_status=200 response={"jsonrpc":"2.0","id":0,"result":null}
[13:42:34.057] auth=OK method=remove_preimage upstream_status=200 response={"jsonrpc":"2.0","id":1,"result":null}
```

## Phone Startup & Queue Drain Proof

- Seeded `files/fiber-data/fiber/watchtower-retry-queue.json` (`330` bytes) with FIFO `create_preimage` + `remove_preimage` (`payment_hash`: `0x9f72ea0cf49536e3c66c787f705186df9a4378083753ae9536d65b3ad7fcddc4`).
- Phone started (`[14:42:33.869] start -> OK: Fiber started`, local UTC `13:42:33.869`).
- Both RPCs reached the watchtower within `0.2 s` (`13:42:34.040` and `13:42:34.057` UTC) with valid `Authorization: Bearer ...` header and returned `result: null`.
- `adb shell "run-as com.ebube.fiberstudio ls -la files/fiber-data/fiber"` confirmed `watchtower-retry-queue.json` was atomically deleted after draining.
