#!/bin/sh
# Build (optional), tag, publish a GitHub Release and print download links.
#
# Usage:
#   sh scripts/release.sh [version]
#   version defaults to android:versionName in AndroidManifest.xml.
#
# Outputs (under adaptation/output/):
#   carplay-mini-Android43-<version>.apk
#   carplay-mini-source-<version>.tar.gz   (git archive, tracked files only)
#
# Prerequisites: gh authenticated (repo scope), git working tree clean.
# Overrides: JAVA_HOME, DIPLAY_WORKSPACE, GH_REPO, RELEASE_VERSION,
#            SKIP_BUILD=1 to reuse the existing APK.
set -eu

repo_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
workspace=${DIPLAY_WORKSPACE:-$(CDPATH= cd -- "$repo_root/.." && pwd)}
manifest="$repo_root/adaptation/receiver/AndroidManifest.xml"
repo=${GH_REPO:-popstar9527/facai-carplay}

version=${RELEASE_VERSION:-$(grep -oE 'android:versionName="[^"]+"' "$manifest" | sed -E 's/.*"([^"]+)".*/\1/')}
tag="v$version"
apk_dir="$repo_root/adaptation/output"
apk_src="$apk_dir/DiPlay-Android43-Wireless-Experimental.apk"
apk_name="carplay-mini-$version-android43.apk"
apk_pkg="$apk_dir/$apk_name"
src_name="carplay-mini-source-$version.tar.gz"

# 1) Build unless skipped.
if [ "${SKIP_BUILD:-0}" != "1" ]; then
  echo "==> Building legacy APK..."
  JAVA_HOME=${JAVA_HOME:-"$workspace/tools/jdk-11"} DIPLAY_WORKSPACE="$workspace" \
    sh "$repo_root/scripts/build-legacy.sh"
fi

[ -f "$apk_src" ] || { echo "APK not found: $apk_src" >&2; exit 1; }

# 2) Verify the APK: v1 signature, package, minSdk.
echo "==> Verifying APK..."
"$workspace/tools/android-sdk/build-tools/android-14/apksigner" verify --verbose --min-sdk-version 18 "$apk_src"

# 3) Stage the APK under an ASCII-safe asset name and pack the source archive.
echo "==> Packing source archive..."
cp "$apk_src" "$apk_pkg"
git -C "$repo_root" archive --format=tar.gz --prefix="carplay-mini/" -o "$apk_dir/$src_name" HEAD

# 4) Tag and publish the release.
if ! git -C "$repo_root" rev-parse "$tag" >/dev/null 2>&1; then
  git -C "$repo_root" tag "$tag"
  git -C "$repo_root" push origin "$tag"
else
  echo "tag $tag already exists; reusing it"
fi

notes="CarPlay mini $version — Android 4.3/4.4 (API 18), armeabi-v7a.

- Wireless-first; choose iPhone, manual disconnect / reconnect.
- Opens and returns to the last paired iPhone automatically; boot reconnects to it.
- Home page shows live status, stage and a progress bar with a percentage; it stays on home while connecting and enters CarPlay once the session activates.
- Two-finger down-fling opens settings.
- Canvas matches the real head-unit screen aspect ratio; smaller video queue and drop-oldest frame policy cut latency and stutter.
- Steering wheel media keys: standard next/previous/play-pause key codes map by default (aligned with CarUp, learned bindings still take priority); play/pause HID report index corrected to 3.
- Stability: reconnect circuit-breaker cooldown after repeated failures, hung-session self-healing, and a robust mode (800x480, 20 fps, 400ms buffer, HEVC off) for weak links.
- Install on the car head unit, not the iPhone."

echo "==> Creating release $tag on $repo ..."
gh release create "$tag" "$apk_pkg" "$apk_dir/$src_name" \
  --repo "$repo" --title "CarPlay mini $version (Android 4.3)" --notes "$notes"

# 5) Archive the final APK into one local folder (same place every release).
archive_dir="$workspace/delivery/apk"
mkdir -p "$archive_dir"
cp "$apk_pkg" "$archive_dir/$apk_name"
( cd "$archive_dir" && sha256sum "$apk_name" > SHA256SUMS.txt )
echo "Archived APK: $archive_dir/$apk_name"

# 6) Print release page and asset download links.
echo
gh release view "$tag" --repo "$repo" --json url \
  --jq '"Release: " + .url'
gh release view "$tag" --repo "$repo" --json assets \
  --jq '.assets[] | "Download: " + .name + "  " + .url'
