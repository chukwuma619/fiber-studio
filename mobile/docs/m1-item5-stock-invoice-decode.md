# M1 Item 5: JIT Invoice `parse_invoice` on Pinned vs. Stock Upstream `fnn`

- **Date:** 2026-12-17
- **Source invoice:** Generated live on Vivo `V2109` (`fiber-studio` Android `v0.0.2` / `76e4ccf`) while connected to Studio LSP (`0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e` at `/ip4/89.167.51.39/tcp/8228/p2p/QmbR399QwPLJTfW8QE3LukD1f5aHZENqw6CkaT2AYhZZZS`):

```text
fibt1000000001pz8hsaafxumczxuy2fhdv6g2an8hagsmzm66smaxf7vsffe4tt6lgwhsdejxzngedmymsxur8ywdhrxt3h3p2ja6h52f9ae3mx5qprydq5qjn958g0sphllcmvw9gxt4uxyxe3j53svwzav5qa5aqq42fr9rwd9wede932hmhs76vwzqcgwn7xf7ghld2c93yy6z0mjtpzgwl0krgjhrp3dpm0mum2wts7ym93v5zmzsvtnxqtl0qnhck4ctvppcwhfql4vdutyl7whcljypacmqkmgsy2hdu0a59zhnmqmtdargauu9p7ne3ujr3wspaxwutkazfyqen34eyp7gzlq87rgxxy90gn3942pylfcwk4yfcf3kc0hjdfvasgygsjd0essvm8l9khfe5h3lrpat93jhq3nmc66zgj3t373mjgcy4qq5gw33p
```

---

## 1. Pinned fork (`chukwuma619/fiber` tag `v0.11.0-rc3-jit.1` / `76e4ccf2`)

- **Binary:** `fnn Fiber v0.11.0-rc3 (76e4ccf 2026-12-16)` (`target/release/fnn`, SHA-256 `a17c87dc6aa6687ad3ffda49d86f72910c7f5edc27a99ca31f1c608e12e5e63c`)
- **Output (`parse_invoice`):**

```json
{"jsonrpc":"2.0","id":1,"result":{"invoice":{"currency":"Fibt","amount":"0x5f5e100","signature":"191311151904011e08021f00071e0308060604050f08131105150a01041f09180e1615040918091116180f17120d090c1d1008040810120d0f1910100c1b071f05161709191417111f03011d0b051112170011131b181a1a020812110b111e111b12081804150000","data":{"timestamp":"0x1a28418100b","payment_hash":"0x770635f009c93da009a34c174740e98de813dbca2febeedd4b17ce9cf1d44950","attrs":[{"description":"debug-test"},{"feature":["TRAMPOLINE_ROUTING_OPTIONAL"]},{"trampoline_route_hint":"0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e"},{"jit_open_fee":"0x3b9aca00"},{"final_htlc_minimum_expiry_delta":"0x927c00"},{"payee_public_key":"02d9fd7ab5c02b050e1d6089cb18e883d81a7e6dd69368104d9f15e14ce0bb274f"}]}}}}
```

## 2. Stock upstream `develop` (`nervosnetwork/fiber@ee646fd5`)

- **Binary:** `fnn Fiber v0.11.0-rc3 (ee646fd 2026-12-14)`
- **Output (`parse_invoice`):**

```json
{"jsonrpc":"2.0","id":1,"error":{"code":-32000,"message":"Molecule error: InvoiceAttrReader item id (=11) is an unknown id, only has 11 kind of items"}}
```

## 3. Stock upstream release `v0.11.0-rc2` (`nervosnetwork/fiber@b6f722f5`)

- **Binary:** `fnn Fiber v0.11.0-rc2 (b6f722f 2026-12-02)`
- **Output (`parse_invoice`):**

```json
{"jsonrpc":"2.0","id":1,"error":{"code":-32000,"message":"Molecule error: InvoiceAttrReader item id (=11) is an unknown id, only has 11 kind of items"}}
```

## Conclusion

- Upstream `ee646fd5` and `v0.11.0-rc2` only define 11 `InvoiceAttr` Molecule variants (IDs `0..=10`) and reject `JitOpenFee` (ID `11`) during `parse_invoice`.
- Only the pinned fork (`v0.11.0-rc3-jit.1` / `76e4ccf2`, and re-confirmed on `v0.11.0-rc3-jit.2` / `b36e7bf8`) decodes `jit_open_fee` (`0x3b9aca00` = `1_000_000_000` shannons = `10` CKB) and `trampoline_route_hint`, confirming why both payers and Studio LSP must run the pinned fork rather than stock `fnn`.

## 4. Re-confirmation on `v0.11.0-rc3-jit.2` (`chukwuma619/fiber@b36e7bf8`)

- **Binary:** `target/release/fnn` (`v0.11.0-rc3-jit.2`, SHA-256 `3a61c9d523166f7e199b0f0d6fb2a8df273c88ecd6eb7d882a0f1dbd39111280`)
- **Output (`parse_invoice`):**
  - `attrs`: `[{"description": "debug-test"}, {"feature": ["TRAMPOLINE_ROUTING_OPTIONAL"]}, {"trampoline_route_hint": "0323292c86026e71a3a70d2b1ca5a43dee8f1d6bc3deb990c78799eafa2f71fe1e"}, {"jit_open_fee": "0x3b9aca00"}, {"final_htlc_minimum_expiry_delta": "0x927c00"}, {"payee_public_key": "02d9fd7ab5c02b050e1d6089cb18e883d81a7e6dd69368104d9f15e14ce0bb274f"}]`
