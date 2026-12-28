# Fiber Studio Mobile

Native mobile clients for Fiber Studio:

- `android/` — Kotlin + Gradle Kotlin DSL app (`com.ebube.fiberstudio`, `arm64-v8a`, `minSdk 24`, `compileSdk 37`; `androidx.core:core-ktx:1.20.0` requires `minSdk >= 24` and `compileSdk >= 37`, while `libfiber_ffi.so` itself targets API 23+)
- `ios/` — Swift + Xcode app (`com.ebube.fiberstudio`, iOS 15.0+)

Prebuilt native libraries come from [`chukwuma619/fiber-ffi`](https://github.com/chukwuma619/fiber-ffi). The Rust code stays in `fiber-ffi`; it is not vendored or submoduled here.

## Download & Try It (Android Testnet POC)

Pre-built Android APKs are published as **Pre-releases** under tags starting with `mobile-v*` on [GitHub Releases](https://github.com/chukwuma619/fiber-studio/releases).

> **Testnet POC only** — Do not import mainnet keys or send real funds.

1. Download `fiber-studio-android-<tag>-arm64-v8a.apk` on an `arm64-v8a` Android device (Android 7.0+).
2. Open the APK and allow **Install unknown apps** if prompted.
3. Launch **Fiber Studio** (Studio Testnet LSP and 0-CKB JIT channels are pre-configured out of the box):
   - **Wallet**: Tap **Generate Testnet Key** (or import a 32-byte testnet hex key).
   - **Node & Sync**: Tap **Start Node** — the first cold sync takes ~1–2 min (~16–20 s on warm restart), then the node starts and connects to Studio Testnet LSP automatically.
   - **Receive / Pay**: Use **Receive** to create & share an invoice (with QR code) right away, or **Pay** to scan a `fibt1…` invoice QR code (camera or photo picker) or paste it directly. Open **Config & JIT Preset** only if you want custom overrides or an external watchtower.

## Pinning & Fetching Libraries

`mobile/fiber-ffi.pin` pins the exact `fiber-ffi` GitHub release, source commit, and archive SHA-256 checksums:

- `repo`: GitHub repository (`chukwuma619/fiber-ffi`)
- `tag`: release tag (`v0.0.1`)
- `sha`: full 40-character git commit SHA tagged by that release (`50512020ded5917cd7c7a6e53ab84e34adb75bd9`)
- `android_arm64_v8a_sha256`, `ios_arm64_sha256`, `ios_sim_arm64_sha256`: expected SHA-256 digests of the release tarballs

The fetch script downloads the public release tarballs over HTTPS with `curl`, verifies each tarball against its pinned SHA-256 digest, and installs the binaries and `fiber_ffi.h` into gitignored paths. No GitHub login or repository secrets are required.

### Fetch Android (`arm64-v8a`)

```bash
./mobile/scripts/fetch-fiber-ffi.sh
```

Installs:

- `mobile/android/app/src/main/jniLibs/arm64-v8a/libfiber_ffi.so`
- `mobile/android/app/src/main/cpp/include/fiber_ffi.h`

### Fetch iOS (`iphoneos` + `iphonesimulator`, `arm64`)

```bash
./mobile/scripts/fetch-fiber-ffi.sh --ios
```

Installs:

- `mobile/ios/FiberStudio/Libs/iphoneos/libfiber_ffi.dylib` and `include/fiber_ffi.h`
- `mobile/ios/FiberStudio/Libs/iphonesimulator/libfiber_ffi.dylib` and `include/fiber_ffi.h`
- `mobile/ios/FiberStudio/fiber_ffi.h` (next to `FiberStudio-Bridging-Header.h`)

## Building

### Android

```bash
./mobile/scripts/fetch-fiber-ffi.sh
cd mobile/android
./gradlew assembleDebug
```

Output APK: `mobile/android/app/build/outputs/apk/debug/app-debug.apk`.

### iOS (Simulator)

Requires macOS with full Xcode installed.

```bash
./mobile/scripts/fetch-fiber-ffi.sh --ios
cd mobile/ios
xcodebuild \
  -project FiberStudio.xcodeproj \
  -scheme FiberStudio \
  -sdk iphonesimulator \
  ARCHS=arm64 \
  ONLY_ACTIVE_ARCH=NO \
  CODE_SIGNING_ALLOWED=NO \
  build
```

## Release Safety (Mobile vs Desktop)

Both the desktop auto-updater (`app/src-tauri/tauri.conf.json:28-29`) and the website download page (`website/lib/releases.ts:1-3`) read `https://github.com/chukwuma619/fiber-studio/releases/latest` (and its `latest.json` / desktop installer assets).

Therefore, any future `mobile-v*` release in this repository **MUST** be published with `prerelease: true` and `make_latest: false` (enforced in `.github/workflows/mobile-release.yml`). Publishing a mobile release as "latest" will break desktop auto-updates and the website download page.

### Publishing a Signed Mobile Release

1. Generate a one-time release keystore locally (keep this file safe and **never commit it**):

   ```bash
   keytool -genkeypair -v \
     -keystore fiber-studio-release.keystore \
     -alias fiberstudio \
     -keyalg RSA -keysize 2048 -validity 10000
   ```

2. Base64-encode the keystore and add these 4 repository secrets in **Settings → Secrets and variables → Actions**:
   - `ANDROID_KEYSTORE_BASE64`: output of `base64 -i fiber-studio-release.keystore | tr -d '\n'`
   - `ANDROID_KEYSTORE_PASSWORD`: keystore password
   - `ANDROID_KEY_ALIAS`: `fiberstudio`
   - `ANDROID_KEY_PASSWORD`: key password

3. Bump `versionCode` / `versionName` in `mobile/android/app/build.gradle.kts`, push to `main`, and push a `mobile-v*` tag:

   ```bash
   git tag mobile-v0.2.0-poc.1
   git push origin mobile-v0.2.0-poc.1
   ```

   This triggers `.github/workflows/mobile-release.yml`, which runs unit tests, builds and verifies the signed `arm64-v8a` APK, generates `SHA256SUMS.txt`, and publishes a GitHub **Pre-release** (`--prerelease --latest=false`).

## Credits

The embedded CKB Light Client gateway comes from joii2020's dev.ckb-light-cli branch (merged in #1). MIT licensed, see LICENSE.
