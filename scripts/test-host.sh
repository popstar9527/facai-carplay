#!/bin/sh
# Host-side JVM unit tests for the legacy Android 4.3 CarPlay receiver.
#
# These tests run on the build machine (no car head unit / iPhone required).
# They cover connection policy, audio routing, pairing/TLS, transport, crypto,
# timeline, diagnostics, video state and update logic. Native ARM JNI backend
# assertions are skipped here: those only load on a real armeabi-v7a head unit.
#
# Prerequisite: run scripts/build-legacy.sh first so build/receiver.jar exists.
#
# Overrides: JAVA_HOME, DIPLAY_WORKSPACE, DIPLAY_KOTLIN_DIR, DIPLAY_DEPS_DIR,
#            DIPLAY_AUTH_ASSETS_DIR.
set -eu

repo_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
workspace=${DIPLAY_WORKSPACE:-$(CDPATH= cd -- "$repo_root/.." && pwd)}
rec="$repo_root/adaptation/receiver"

java_home=${JAVA_HOME:-"$workspace/tools/jdk-11"}
kotlin_dir=${DIPLAY_KOTLIN_DIR:-"$workspace/tools/kotlinc"}
deps_dir=${DIPLAY_DEPS_DIR:-"$workspace/downloads"}
auth_dir=${DIPLAY_AUTH_ASSETS_DIR:-"$workspace/auth"}

build="$rec/build/host-test"
mkdir -p "$build/support"

if [ ! -f "$rec/build/receiver.jar" ]; then
  echo "missing $rec/build/receiver.jar — run scripts/build-legacy.sh first" >&2
  exit 1
fi

# 1) Generate the upstream baseline plist mirror used by compatibility tests.
upstream_plist="$repo_root/shared/src/main/java/com/shilapi/xcertplay/airplay/AirPlayInfoPlist.kt"
python3 - "$upstream_plist" "$build/BaselineAirPlayInfoPlist.kt" <<'PY'
from pathlib import Path
import sys
src, dst = map(Path, sys.argv[1:])
Path(dst).write_text(src.read_text().replace(
    'object AirPlayInfoPlist {', 'object BaselineAirPlayInfoPlist {'))
PY

# 2) Compile Android stub shims (android.util.Base64 / Log) for the JVM.
"$java_home/bin/javac" -source 8 -target 8 -d "$build/support" \
  "$rec/test-support/android/util/Base64.java" \
  "$rec/test-support/android/util/Log.java"

# 3) Compile the test sources against the built receiver.jar.
deps_cp="$deps_dir/junit-4.13.2.jar:$deps_dir/hamcrest-core-1.3.jar:$deps_dir/bcprov-jdk15to18-1.79.jar:$deps_dir/bctls-jdk15to18-1.79.jar:$deps_dir/bcutil-jdk15to18-1.79.jar:$deps_dir/jmdns-3.5.9.jar:$deps_dir/slf4j-api-1.7.36.jar:$deps_dir/slf4j-nop-1.7.36.jar:$deps_dir/concentus-1.0.2.jar"
base_cp="$rec/build/receiver.jar:$deps_cp:$kotlin_dir/lib/kotlin-stdlib.jar"
"$java_home/bin/java" -Xmx2g -cp "$kotlin_dir/lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -kotlin-home "$kotlin_dir" -jvm-target 1.8 -Xfriend-paths="$rec/build/receiver.jar" \
  -classpath "$base_cp" -d "$build/tests.jar" "$rec/tests" "$build/BaselineAirPlayInfoPlist.kt"

run_group() {
  label="$1"; stack_prop="$2"; shift 2
  [ "$#" -eq 0 ] && return 0
  echo "----- $label -----"
  "$java_home/bin/java" -Xmx2g $stack_prop -Ddiplay.runtime.assets="$auth_dir" \
    -cp "$build/tests.jar:$build/support:$base_cp" \
    org.junit.runner.JUnitCore "$@"
}

# Plain JVM logic (default network stack).
NORMAL="\
local.airuize.receiver.ConnectionStartPolicyTest \
local.airuize.receiver.ReceiverUpdatePolicyTest \
local.airuize.receiver.SettingsPoliciesTest \
local.airuize.receiver.LegacyCompatibilityTest \
local.airuize.receiver.LegacyLockdownTlsTest \
local.airuize.receiver.LegacyNtb16AssemblerTest \
local.airuize.receiver.LegacyPcmTimelineTest \
local.airuize.receiver.LegacyVehicleSpeedTest \
local.airuize.receiver.NcmPortCountersTest \
local.airuize.receiver.PlaybackOccupancyTest \
local.airuize.receiver.TransportEvidenceTest \
local.airuize.receiver.LegacyExpansionTest \
local.airuize.receiver.AudioDiagnosticDispatcherTest \
local.airuize.receiver.DirectAudioRouterTest \
local.airuize.receiver.KernelAudioDiagnosticsTest \
local.airuize.receiver.LegacyAsyncUsbReaderTest \
local.airuize.receiver.LegacyAudioIngressTest \
local.airuize.receiver.LegacyAudioReceiverTest \
local.airuize.receiver.LogUploadTest \
local.airuize.receiver.UpdateDownloadTest \
local.airuize.receiver.UsbPipelineAndSpeedTest \
local.airuize.receiver.VideoPauseTransportTest \
local.airuize.receiver.VideoSurfaceStateTest"

# IPv4 stack and IPv6 stack must be started as separate JVMs.
IPV4="local.airuize.receiver.LegacyIpv4TransportTest"
IPV6="local.airuize.receiver.LegacyIpv6TransportTest"

# Skipped on the host: backend assertion requires the loaded ARM native library.
SKIP="local.airuize.receiver.LegacyAudioCryptoTest (native ARM backend — verify on a real head unit)"

run_group "JVM logic" "" $NORMAL
run_group "IPv4 stack" "-Djava.net.preferIPv4Stack=true" $IPV4
run_group "IPv6 stack" "-Djava.net.preferIPv4Stack=false" $IPV6

echo "----- skipped -----"
echo "$SKIP"
echo "All host-side tests finished."
