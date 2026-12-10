#!/bin/sh
# Local build: reuse the audited prebuilt ARM EABI5 JNI library shipped in the
# official experimental APK (same 0.2.36 source snapshot), instead of running the
# Zig 0.13 cross-compiler. The prebuilt .so is placed under build/native before
# this script runs. It is then audited by verify_native.py exactly like upstream.
set -eu
project_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
output_dir="$project_dir/build/native/lib/armeabi-v7a"
mkdir -p "$output_dir"
so="$output_dir/libdiplay_usb.so"
if [ ! -f "$so" ]; then
  echo "Missing prebuilt $so; place the audited libdiplay_usb.so there before building." >&2
  exit 1
fi
python3 "$project_dir/verify_native.py" "$so"
