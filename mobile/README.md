# Fiber Studio Mobile

Native mobile clients for Fiber Studio:

- `android/` — Kotlin + Gradle Kotlin DSL app (`com.ebube.fiberstudio`, `arm64-v8a`, `minSdk 24`, `compileSdk 37`; `androidx.core:core-ktx:1.20.0` requires `minSdk >= 24` and `compileSdk >= 37`, while `libfiber_ffi.so` itself targets API 23+)
- `ios/` — Swift + Xcode app (`com.ebube.fiberstudio`, iOS 15.0+)

Prebuilt native libraries come from [`chukwuma619/fiber-ffi`](https://github.com/chukwuma619/fiber-ffi). The Rust code stays in `fiber-ffi`; it is not vendored or submoduled here.

## Pinning & Fetching Libraries

`mobile/fiber-ffi.pin` pins the exact upstream `fiber-ffi` commit and CI run:

- `repo`: GitHub repository (`chukwuma619/fiber-ffi`)
- `sha`: full 40-character git commit SHA on `master`
- `run_id`: successful `CI` workflow run ID for that commit

The fetch script downloads the pinned GitHub Actions artifacts, verifies that the tarball filenames match the pinned `sha`, and installs the binaries and `fiber_ffi.h` into gitignored paths.

### Prerequisites

- GitHub CLI (`gh`), authenticated locally with `gh auth login`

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

## Artifact & CI Limits

- GitHub Actions artifacts expire after 90 days by default.
- Downloading artifacts requires authentication: locally via `gh auth login`, and in CI via a token with `Actions: read` on `chukwuma619/fiber-ffi` (configured as repository secret `FIBER_FFI_ACTIONS_TOKEN`).
- The long-term fix once artifacts age out is to publish a pinned `fiber-ffi` prerelease from a tagged commit.

## Release Safety (Mobile vs Desktop)

Both the desktop auto-updater (`app/src-tauri/tauri.conf.json:28-29`) and the website download page (`website/lib/releases.ts:1-3`) read `https://github.com/chukwuma619/fiber-studio/releases/latest` (and its `latest.json` / desktop installer assets).

Therefore, any future `mobile-v*` release in this repository **MUST** be published with `prerelease: true` and `make_latest: false`. Publishing a mobile release as "latest" will break desktop auto-updates and the website download page.

## Credits

The embedded CKB Light Client gateway comes from joii2020's dev.ckb-light-cli branch (merged in #1). MIT licensed, see LICENSE.
