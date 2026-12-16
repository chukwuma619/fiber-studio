#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
MOBILE_DIR="$(cd -- "${SCRIPT_DIR}/.." && pwd)"
PIN_FILE="${MOBILE_DIR}/fiber-ffi.pin"

usage() {
  cat <<'EOF'
Usage: fetch-fiber-ffi.sh [--ios | --all]

Downloads prebuilt fiber-ffi libraries from the pinned GitHub Actions run
defined in mobile/fiber-ffi.pin.

Options:
  (default)  Fetch Android arm64-v8a library and header
  --ios      Fetch iOS device + simulator dylibs and headers
  --all      Fetch both Android and iOS artifacts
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
sha=""
run_id=""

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
    sha) sha="$value" ;;
    run_id) run_id="$value" ;;
    *)
      echo "error: unknown key '$key' in $PIN_FILE" >&2
      exit 1
      ;;
  esac
done < "$PIN_FILE"

if [ -z "$repo" ] || [ -z "$sha" ] || [ -z "$run_id" ]; then
  echo "error: $PIN_FILE must define repo, sha, and run_id" >&2
  exit 1
fi

if ! command -v gh >/dev/null 2>&1; then
  echo "error: GitHub CLI (gh) is required. Install it and run 'gh auth login'." >&2
  exit 1
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

fetch_android() {
  local dl_dir="${TMP_DIR}/android"
  local extract_dir="${TMP_DIR}/android-extracted"
  local expected_tar="fiber-ffi-${sha}-android-arm64-v8a.tar.gz"

  mkdir -p "$dl_dir" "$extract_dir"
  echo "Downloading fiber-ffi-android-arm64-v8a from ${repo} run ${run_id}..."
  gh run download "$run_id" -R "$repo" -n fiber-ffi-android-arm64-v8a -D "$dl_dir"

  local tarballs=("$dl_dir"/*.tar.gz)
  if [ ! -e "${tarballs[0]}" ]; then
    echo "error: no tarball found in fiber-ffi-android-arm64-v8a artifact" >&2
    exit 1
  fi
  if [ "${#tarballs[@]}" -ne 1 ]; then
    echo "error: expected 1 tarball in fiber-ffi-android-arm64-v8a, found ${#tarballs[@]}" >&2
    exit 1
  fi

  local actual_name
  actual_name="$(basename -- "${tarballs[0]}")"
  if [ "$actual_name" != "$expected_tar" ]; then
    echo "error: SHA mismatch in artifact tarball name: expected '${expected_tar}', got '${actual_name}'" >&2
    exit 1
  fi

  tar -xzf "${tarballs[0]}" -C "$extract_dir"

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
  echo "Installed Android libfiber_ffi.so and fiber_ffi.h for sha ${sha}"
}

fetch_ios() {
  local dl_dir="${TMP_DIR}/ios"
  local extract_dir="${TMP_DIR}/ios-extracted"
  local expected_dev="fiber-ffi-${sha}-ios-arm64.tar.gz"
  local expected_sim="fiber-ffi-${sha}-ios-sim-arm64.tar.gz"

  mkdir -p "$dl_dir" "$extract_dir"
  echo "Downloading fiber-ffi-ios from ${repo} run ${run_id}..."
  gh run download "$run_id" -R "$repo" -n fiber-ffi-ios -D "$dl_dir"

  local tarballs=("$dl_dir"/*.tar.gz)
  if [ ! -e "${tarballs[0]}" ] || [ "${#tarballs[@]}" -ne 2 ]; then
    echo "error: expected 2 tarballs in fiber-ffi-ios artifact" >&2
    exit 1
  fi

  if [ ! -f "${dl_dir}/${expected_dev}" ] || [ ! -f "${dl_dir}/${expected_sim}" ]; then
    echo "error: SHA mismatch in iOS artifact tarballs: expected '${expected_dev}' and '${expected_sim}'" >&2
    ls -1 "$dl_dir" >&2
    exit 1
  fi

  tar -xzf "${dl_dir}/${expected_dev}" -C "$extract_dir"
  tar -xzf "${dl_dir}/${expected_sim}" -C "$extract_dir"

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
  echo "Installed iOS dylibs and fiber_ffi.h for sha ${sha}"
}

if [ "$FETCH_ANDROID" -eq 1 ]; then
  fetch_android
fi

if [ "$FETCH_IOS" -eq 1 ]; then
  fetch_ios
fi
