#!/usr/bin/env bash
# Builds the llama.cpp inference engine (libgrammarkey-llama.so) for every
# Android ABI and drops the result into app/src/main/jniLibs/<abi>/.
#
# The engine is what runs GGUF models inside the app, so it has to be built
# before the APK can use the on-device model.
#
# Requirements: Android SDK with NDK (r26), CMake 3.22+, Ninja.
#
#   ./native/build_native.sh            # build with an existing llama.cpp checkout
#   LLAMA_SRC_DIR=../llama.cpp ./native/build_native.sh
#   ./native/build_native.sh --clone    # clone llama.cpp next to this repo first
set -e

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
NDK_VERSION="${NDK_VERSION:-26.1.10909125}"
LLAMA_VERSION="${LLAMA_VERSION:-b4567}"
LLAMA_SRC_DIR="${LLAMA_SRC_DIR:-$(cd "$REPO_ROOT/.." && pwd)/llama.cpp}"

ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64}"

if [ "${1:-}" = "--clone" ]; then
  if [ ! -d "$LLAMA_SRC_DIR" ]; then
    echo "cloning llama.cpp into $LLAMA_SRC_DIR"
    git clone --depth 1 https://github.com/ggml-org/llama.cpp "$LLAMA_SRC_DIR"
  fi
fi

if [ ! -d "$LLAMA_SRC_DIR" ]; then
  echo "llama.cpp sources not found at $LLAMA_SRC_DIR"
  echo "run this script with --clone, or set LLAMA_SRC_DIR to a checkout"
  exit 1
fi

NDK="$ANDROID_SDK/ndk/$NDK_VERSION"
CMAKE="$ANDROID_SDK/cmake/3.22.1/bin/cmake"
STRIP="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"
SYSROOT="$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib"
OUT="$REPO_ROOT/app/src/main/jniLibs"

triple_for() {
  case "$1" in
    arm64-v8a)   echo aarch64-linux-android ;;
    armeabi-v7a) echo arm-linux-androideabi ;;
    x86_64)      echo x86_64-linux-android ;;
    *)           echo "" ;;
  esac
}

for ABI in $ABIS; do
  echo "=== building $ABI ==="
  rm -rf "$REPO_ROOT/native/build-$ABI"
  "$CMAKE" -S "$REPO_ROOT/native" -B "$REPO_ROOT/native/build-$ABI" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" \
    -DANDROID_PLATFORM=android-24 \
    -DCMAKE_BUILD_TYPE=Release \
    -DLLAMA_SRC_DIR="$LLAMA_SRC_DIR" \
    -DANDROID_STL=c++_shared
  "$CMAKE" --build "$REPO_ROOT/native/build-$ABI" --target grammarkey-llama -- -j"$(nproc)"

  mkdir -p "$OUT/$ABI"
  cp "$REPO_ROOT/native/build-$ABI/libgrammarkey-llama.so" "$OUT/$ABI/"

  # The engine links against the shared C++ runtime, so it travels with it.
  TRIPLE="$(triple_for "$ABI")"
  if [ -n "$TRIPLE" ]; then
    cp "$SYSROOT/$TRIPLE/libc++_shared.so" "$OUT/$ABI/libc++_shared.so"
  fi

  # Unstripped the library is ~60 MB; stripping keeps the APK installable.
  for SO in "$OUT/$ABI"/*.so; do
    "$STRIP" --strip-unneeded "$SO"
    echo "  $(basename "$SO"): $(stat -c %s "$SO") bytes"
  done
done

echo "=== NATIVE LIBS READY ==="
echo "now run: ./gradlew :app:assembleDebug"
