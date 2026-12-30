#!/usr/bin/env bash
# Cross-compile the SwiftFile Rust core for Android with cargo-ndk.
#
# Prerequisites:
#   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
#   cargo install cargo-ndk
#   Android NDK installed and ANDROID_NDK_HOME (or ANDROID_SDK_ROOT) set
#
# Output: app/src/main/jniLibs/<abi>/libswiftfile_core.so
set -euo pipefail
cd "$(dirname "$0")/../rust-core"

cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -o ../app/src/main/jniLibs \
  build --release "$@"

echo "Built libswiftfile_core.so -> app/src/main/jniLibs/{arm64-v8a,armeabi-v7a,x86_64}"
