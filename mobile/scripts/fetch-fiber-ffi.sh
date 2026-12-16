#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
MOBILE_DIR="$(cd -- "${SCRIPT_DIR}/.." && pwd)"
PIN_FILE="${MOBILE_DIR}/fiber-ffi.pin"

usage() {
  cat <<'EOF'
Usage: fetch-fiber-ffi.sh [--ios | --all]

Downloads prebuilt fiber-ffi libraries from the pinned GitHub release
defined in mobile/fiber-ffi.pin and verifies their SHA-256 checksums.

Options:
  (default)  Fetch Android arm64-v8a library and header
  --ios      Fetch iOS device + simulator dylibs and headers
  --all      Fetch both Android and iOS release assets
  -h, --help Show this help
EOF
}

FETCH_ANDROID=1
FETCH_IOS=0

while [ "$#" -gt 0 ]; do
  case "$1" in
    --ios)
      FETCH_ANDROID=0
      FETCH_IOS=1
      ;;
    --all)
      FETCH_ANDROID=1
      FETCH_IOS=1
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "error: unknown option: $1" >&2
      usage >&2
      exit 1
      ;;
  esac
  shift
done

if [ ! -f "$PIN_FILE" ]; then
  echo "error: missing pin file: $PIN_FILE" >&2
  exit 1
fi

repo=""
tag=""
sha=""
android_arm64_v8a_sha256=""
ios_arm64_sha256=""
ios_sim_arm64_sha256=""

while IFS='=' read -r key value || [ -n "$key" ]; do
  key="${key#"${key%%[![:space:]]*}"}"
  key="${key%"${key##*[![:space:]]}"}"
  if [ -z "$key" ] || [[ "$key" == \#* ]]; then
    continue
  fi
  value="${value#"${value%%[![:space:]]*}"}"
  value="${value%"${value##*[![:space:]]}"}"
  case "$key" in
    repo) repo="$value" ;;
    tag) tag="$value" ;;
    sha) sha="$value" ;;
    android_arm64_v8a_sha256) android_arm64_v8a_sha256="$value" ;;
    ios_arm64_sha256) ios_arm64_sha256="$value" ;;
    ios_sim_arm64_sha256) ios_sim_arm64_sha256="$value" ;;
    *)
      echo "error: unknown key '$key' in $PIN_FILE" >&2
      exit 1
      ;;
  esac
done < "$PIN_FILE"

if [ -z "$repo" ] || [ -z "$tag" ] || [ -z "$sha" ]; then
  echo "error: $PIN_FILE must define repo, tag, and sha" >&2
  exit 1
fi

if ! command -v curl >/dev/null 2>&1; then
  echo "error: curl is required" >&2
  exit 1
fi

compute_sha256() {
  local file="$1"
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$file" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$file" | awk '{print $1}'
  else
    echo "error: sha256sum or shasum is required for checksum verification" >&2
    exit 1
  fi
}

download_and_verify() {
  local asset_name="$1"
  local expected_sha256="$2"
  local dest_file="$3"

  if [ -z "$expected_sha256" ]; then
    echo "error: missing SHA-256 pin for ${asset_name} in $PIN_FILE" >&2
    exit 1
  fi

  local url="https://github.com/${repo}/releases/download/${tag}/${asset_name}"
  echo "Downloading ${url}..."
  curl -fsSL "$url" -o "$dest_file"

  local actual_sha256
  actual_sha256="$(compute_sha256 "$dest_file")"
  if [ "$actual_sha256" != "$expected_sha256" ]; then
    echo "error: SHA-256 mismatch for ${asset_name}: expected ${expected_sha256}, got ${actual_sha256}" >&2
    exit 1
  fi
}

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

fetch_android() {
  local asset="fiber-ffi-${tag}-android-arm64-v8a.tar.gz"
  local tar_path="${TMP_DIR}/${asset}"
  local extract_dir="${TMP_DIR}/android-extracted"

  mkdir -p "$extract_dir"
  download_and_verify "$asset" "$android_arm64_v8a_sha256" "$tar_path"
  tar -xzf "$tar_path" -C "$extract_dir"

  local src_so="${extract_dir}/android-arm64-v8a/libfiber_ffi.so"
  local src_hdr="${extract_dir}/android-arm64-v8a/include/fiber_ffi.h"
  if [ ! -f "$src_so" ] || [ ! -f "$src_hdr" ]; then
    echo "error: extracted Android archive missing expected files under android-arm64-v8a/" >&2
    exit 1
  fi

  local dst_jni="${MOBILE_DIR}/android/app/src/main/jniLibs/arm64-v8a"
  local dst_inc="${MOBILE_DIR}/android/app/src/main/cpp/include"
  mkdir -p "$dst_jni" "$dst_inc"
  cp "$src_so" "${dst_jni}/libfiber_ffi.so"
  cp "$src_hdr" "${dst_inc}/fiber_ffi.h"
  echo "Installed Android libfiber_ffi.so and fiber_ffi.h (${tag} @ ${sha})"
}

fetch_ios() {
  local dev_asset="fiber-ffi-${tag}-ios-arm64.tar.gz"
  local sim_asset="fiber-ffi-${tag}-ios-sim-arm64.tar.gz"
  local dev_tar="${TMP_DIR}/${dev_asset}"
  local sim_tar="${TMP_DIR}/${sim_asset}"
  local extract_dir="${TMP_DIR}/ios-extracted"

  mkdir -p "$extract_dir"
  download_and_verify "$dev_asset" "$ios_arm64_sha256" "$dev_tar"
  download_and_verify "$sim_asset" "$ios_sim_arm64_sha256" "$sim_tar"
  tar -xzf "$dev_tar" -C "$extract_dir"
  tar -xzf "$sim_tar" -C "$extract_dir"

  local dev_dylib="${extract_dir}/ios-arm64/libfiber_ffi.dylib"
  local dev_hdr="${extract_dir}/ios-arm64/include/fiber_ffi.h"
  local sim_dylib="${extract_dir}/ios-sim-arm64/libfiber_ffi.dylib"
  local sim_hdr="${extract_dir}/ios-sim-arm64/include/fiber_ffi.h"

  if [ ! -f "$dev_dylib" ] || [ ! -f "$dev_hdr" ] || [ ! -f "$sim_dylib" ] || [ ! -f "$sim_hdr" ]; then
    echo "error: extracted iOS archives missing expected dylib or header files" >&2
    exit 1
  fi

  if ! cmp -s "$dev_hdr" "$sim_hdr"; then
    echo "error: device and simulator fiber_ffi.h headers differ" >&2
    exit 1
  fi

  local dst_dev="${MOBILE_DIR}/ios/FiberStudio/Libs/iphoneos"
  local dst_sim="${MOBILE_DIR}/ios/FiberStudio/Libs/iphonesimulator"
  local dst_app="${MOBILE_DIR}/ios/FiberStudio"
  mkdir -p "${dst_dev}/include" "${dst_sim}/include" "$dst_app"

  cp "$dev_dylib" "${dst_dev}/libfiber_ffi.dylib"
  cp "$dev_hdr" "${dst_dev}/include/fiber_ffi.h"
  cp "$sim_dylib" "${dst_sim}/libfiber_ffi.dylib"
  cp "$sim_hdr" "${dst_sim}/include/fiber_ffi.h"
  cp "$dev_hdr" "${dst_app}/fiber_ffi.h"
  echo "Installed iOS dylibs and fiber_ffi.h (${tag} @ ${sha})"
}

if [ "$FETCH_ANDROID" -eq 1 ]; then
  fetch_android
fi

if [ "$FETCH_IOS" -eq 1 ]; then
  fetch_ios
fi
