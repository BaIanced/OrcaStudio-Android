#!/usr/bin/env bash
# Runs the engine tests (app/src/androidTest) on an adb device against the engine of a CI build,
# and prints PASS or FAIL per test.
#   android/scripts/engine_test.sh <serial> <CI apk> [filter]
# filter: e.g. app.orcaandroid.EngineTest#f03_cancelSlicing (comma separated for several).
# The serial may come from ANDROID_SERIAL and the APK from ORCA_APK instead (pass "" for them).
#
# There is no local native build: the engine libraries and the assets are taken from the APK that
# android-apk.yml uploads (artifact OrcaStudio-Android-apk, or a release). The app and the test APK
# are then built here as debug builds with the id suffix .enginetest. That app installs next to the
# others, so their data is not touched; only the .enginetest packages are ever uninstalled.
# Check out the commit the APK was built from (or one that differs in Kotlin only).
#
# Needs: JDK 21 or newer (JAVA_HOME), the Android SDK (ANDROID_HOME), unzip, an arm64-capable device.
# ORCA_TEST_ROOT: build and log folder (default ~/build/orca-enginetest). KEEP=1 leaves the test app
# installed. SKIP_BUILD=1 reuses the last build. GRADLE_ARGS: extra Gradle arguments.
set -euo pipefail

usage="usage: engine_test.sh <serial> <CI apk> [filter]"
serial=${1:-${ANDROID_SERIAL:-}}
apk=${2:-${ORCA_APK:-}}
filter=${3:-}
[ -n "$serial" ] && [ -n "$apk" ] || { echo "$usage" >&2; exit 2; }
[ -f "$apk" ] || { echo "no such APK: $apk" >&2; exit 2; }

here=$(cd "$(dirname "$0")/.." && pwd)
root=${ORCA_TEST_ROOT:-$HOME/build/orca-enginetest}
adb_bin=${ADB:-$(command -v adb || echo "${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb")}
adb=("$adb_bin" -s "$serial")
pkg=io.github.baianced.orcastudio_android.enginetest
runner=$pkg.test/androidx.test.runner.AndroidJUnitRunner

"${adb[@]}" get-state >/dev/null || { echo "device $serial is not available" >&2; exit 2; }

# SKIP_BUILD=1 reuses the APKs of the last run.
if [ "${SKIP_BUILD:-}" != 1 ]; then
    # The CI APK's native libraries and assets, staged where app/build.gradle.kts picks them up. The
    # libraries and assets the local build adds itself are left out.
    rm -rf "$root/apk" "$root/jniLibs" "$root/python-assets" "$root/openscad-jniLibs" "$root/openscad-assets" \
        "$root/gradle/app/generated/assets/packOrcaAssets"
    mkdir -p "$root/apk"
    # Everything is unpacked and then pruned: unzip builds differ in whether "assets/*" includes subfolders.
    unzip -q "$apk" -d "$root/apk"
    rm -rf "$root"/apk/lib/arm64-v8a/libandroidx* "$root/apk/assets/THIRD_PARTY_NOTICES.md" "$root/apk/assets/dexopt"
    [ -f "$root/apk/lib/arm64-v8a/liborca_jni.so" ] || { echo "no liborca_jni.so in $apk" >&2; exit 2; }
    mv "$root/apk/lib" "$root/jniLibs"
    mv "$root/apk/assets" "$root/python-assets" # any static assets folder of the build would do

    # packOrcaAssets is skipped: the assets above are the ones that belong to this engine.
    gradle_root=$(cygpath -m "$root" 2>/dev/null || echo "$root")
    export PATH="${PATH//\"/}" # a quote in PATH (seen on Windows) breaks gradlew
    (cd "$here" && ./gradlew --console=plain -q --no-daemon -Porca.buildRoot="$gradle_root" -Porca.debugIdSuffix=.enginetest \
        -Porca.prebuiltAssets=true ${GRADLE_ARGS:-} :app:assembleDebug :app:assembleDebugAndroidTest)
fi
mkdir -p "$root/out"
rm -f "$root/out/instrument.log" "$root/out/logcat.txt"
app_apk=$root/gradle/app/outputs/apk/debug/app-debug.apk
test_apk=$root/gradle/app/outputs/apk/androidTest/debug/app-debug-androidTest.apk

uninstall() {
    "${adb[@]}" uninstall $pkg.test >/dev/null 2>&1 || true
    "${adb[@]}" uninstall $pkg >/dev/null 2>&1 || true
}
uninstall # every run starts from an empty app
[ "${KEEP:-}" = 1 ] || trap uninstall EXIT
"${adb[@]}" install "$app_apk" >/dev/null
"${adb[@]}" install "$test_apk" >/dev/null

# One line per test from "am instrument -r". A test that started and never ended took the process
# down with it (native crash): it is a FAIL, and the run is restarted without the tests done so far.
results=$root/out/results.txt
: > "$results"
done_tests=
while :; do
    args=()
    [ -z "$filter" ] || args+=(-e class "$filter")
    [ -z "$done_tests" ] || args+=(-e notClass "$done_tests")
    rm -f "$root/out/crashed"
    "${adb[@]}" shell am instrument -w -r "${args[@]}" $runner </dev/null | tr -d '\r' | tee -a "$root/out/instrument.log" |
        awk -v results="$results" -v crashed="$root/out/crashed" '
            function report(verdict, name) { print verdict " " name; print verdict " " name >> results; fflush() }
            /^INSTRUMENTATION_/ { in_stack = 0 }
            /^INSTRUMENTATION_STATUS: class=/ { cls = substr($0, index($0, "=") + 1) }
            /^INSTRUMENTATION_STATUS: test=/ { test = substr($0, index($0, "=") + 1) }
            /^INSTRUMENTATION_STATUS: stack=/ { in_stack = 1; stack = ""; lines = 0; sub(/^[^=]*=/, "") }
            in_stack && !/^[ \t]*at / && lines < 20 { stack = stack "    " $0 "\n"; lines++ }
            /^INSTRUMENTATION_STATUS_CODE: / {
                name = cls "#" test
                if ($2 == 1) running = name
                else {
                    if ($2 == 0) report("PASS", name)
                    else if ($2 == -3 || $2 == -4) report("SKIP", name)
                    else { report("FAIL", name); printf "%s", stack; fflush() }
                    running = ""; stack = ""
                }
            }
            END { if (running != "") { report("FAIL", running); print "    the app process died during this test"; print running > crashed } }
        ' || true
    [ -f "$root/out/crashed" ] || break
    last=$(cat "$root/out/crashed")
    case ",$done_tests," in *",$last,"*) break ;; esac
    done_tests=$(awk '{ print $2 }' "$results" | paste -sd, -)
done

"${adb[@]}" logcat -d -v time -s EngineTest AndroidRuntime DEBUG libc > "$root/out/logcat.txt" 2>/dev/null || true
passed=$(grep -c '^PASS ' "$results" || true)
failed=$(grep -c '^FAIL ' "$results" || true)
echo "$passed passed, $failed failed; logs in $root/out"
# A run that ended early (no device, the class set-up failed) has no results or no final code.
if [ "$passed" -eq 0 ] && [ "$failed" -eq 0 ]; then
    tail -20 "$root/out/instrument.log" >&2
    exit 1
fi
[ "$failed" -eq 0 ] && tail -5 "$root/out/instrument.log" | grep -q '^INSTRUMENTATION_CODE: -1'
