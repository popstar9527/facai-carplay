#!/bin/sh
# Build the legacy Android 4.3 (API 18) CarPlay receiver locally.
#
# Expected workspace layout (tools / downloads / prebuilt stay OUT of git):
#   <workspace>/
#     <repo>/
#       adaptation/receiver/...
#       scripts/build-legacy.sh
#     tools/        JDK 11, Android platform-18, build-tools 34, kotlinc 1.9.24
#     downloads/   fetched dependency jars (fetch_dependencies.py)
#     prebuilt/armeabi-v7a/libdiplay_usb.so   audited native JNI library
#     auth/offline-mfi/identity.pk8, certificate.p7b   runtime identity (not in git)
#
# All paths can be overridden by exporting the matching DIPLAY_* / JAVA_HOME var.
set -eu

repo_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
workspace=${DIPLAY_WORKSPACE:-$(CDPATH= cd -- "$repo_root/.." && pwd)}
receiver_dir="$repo_root/adaptation/receiver"

java_home=${JAVA_HOME:-"$workspace/tools/jdk-11"}
export JAVA_HOME="$java_home"
export DIPLAY_PROBE_JDK_DIR="$java_home"
export DIPLAY_PLATFORM_JAR=${DIPLAY_PLATFORM_JAR:-"$workspace/tools/android-sdk/platforms/android-4.3.1/android.jar"}
export DIPLAY_BUILD_TOOLS_DIR=${DIPLAY_BUILD_TOOLS_DIR:-"$workspace/tools/android-sdk/build-tools/android-14"}
export DIPLAY_KOTLIN_DIR=${DIPLAY_KOTLIN_DIR:-"$workspace/tools/kotlinc"}
export DIPLAY_DEPS_DIR=${DIPLAY_DEPS_DIR:-"$workspace/downloads"}
export DIPLAY_AUTH_ASSETS_DIR=${DIPLAY_AUTH_ASSETS_DIR:-"$workspace/auth"}

# Reuse the audited prebuilt ARM EABI5 JNI library instead of running Zig 0.13.
native_out="$receiver_dir/build/native/lib/armeabi-v7a"
mkdir -p "$native_out"
if [ -f "$workspace/prebuilt/armeabi-v7a/libdiplay_usb.so" ]; then
  cp -f "$workspace/prebuilt/armeabi-v7a/libdiplay_usb.so" "$native_out/"
fi

cd "$receiver_dir"
sh build.sh
