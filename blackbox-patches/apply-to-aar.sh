#!/usr/bin/env bash
#
# Rebuilds app/libs/Bcore-release.aar from the patch sources without a BlackBox checkout.
#
# The AAR ships a prebuilt classes.jar, so each patched class is compiled against that jar plus
# the Android platform jar and the resulting .class files replace the stock ones. No NDK or
# engine source tree is needed; the native libraries inside the AAR are left untouched.
#
# Usage: blackbox-patches/apply-to-aar.sh
# Overrides: JAVA_HOME=/path/to/jdk ANDROID_JAR=/path/to/android.jar
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
AAR=${AAR:-$ROOT/app/libs/Bcore-release.aar}

find_java_tool() {
    local name=$1
    if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/$name" ]; then
        echo "$JAVA_HOME/bin/$name"
    elif [ -x "/opt/android-studio/jbr/bin/$name" ]; then
        echo "/opt/android-studio/jbr/bin/$name"
    else
        command -v "$name"
    fi
}

JAVAC=$(find_java_tool javac)

if [ -z "${ANDROID_JAR:-}" ]; then
    SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
    ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)
fi
if [ -z "${ANDROID_JAR:-}" ] || [ ! -f "$ANDROID_JAR" ]; then
    echo "error: no android.jar found; set ANDROID_JAR" >&2
    exit 1
fi

[ -f "$AAR" ] || { echo "error: $AAR not found" >&2; exit 1; }

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/aar" "$WORK/out"

echo "javac:       $JAVAC"
echo "android.jar: $ANDROID_JAR"
echo "aar:         $AAR"

unzip -q "$AAR" -d "$WORK/aar"
[ -f "$WORK/aar/classes.jar" ] || { echo "error: AAR has no classes.jar" >&2; exit 1; }

# 1. Compile the replacement classes against the prebuilt engine and the platform jar.
"$JAVAC" -source 8 -target 8 -nowarn -bootclasspath "$ANDROID_JAR" \
    -cp "$WORK/aar/classes.jar" -d "$WORK/out" \
    "$ROOT/blackbox-patches/src/top/niunaijun/blackbox/fake/service/IPackageManagerProxy.java" \
    "$ROOT/blackbox-patches/hooks/IActivityManagerProxy.java" \
    "$ROOT/blackbox-patches/hooks/IPermissionManagerProxy.java" \
    "$ROOT/blackbox-patches/hooks/NetworkPermissionCompat.java" \
    "$ROOT/blackbox-patches/src/top/niunaijun/blackbox/core/system/pm/BPackageManagerService.java"

# 2. Swap in the new classes. The ActivityManager hook is a single inner class the proxy
#    discovers through @ProxyMethod, so the rest of that proxy stays exactly as shipped.
#    BPackageManagerService is replaced with its two classes (the BroadcastReceiver inner class
#    calls the synthetic access$000 of the replacement class).
SERVICE=top/niunaijun/blackbox/fake/service
PM=top/niunaijun/blackbox/core/system/pm
(cd "$WORK/aar" && zip -q -d classes.jar \
    "$SERVICE/IPackageManagerProxy*.class" \
    "$SERVICE/IActivityManagerProxy\$checkPermission.class" \
    "$SERVICE/IPermissionManagerProxy*.class" \
    "$SERVICE/NetworkPermissionCompat.class" \
    "$PM/BPackageManagerService*.class")
# zip's own wildcard handling silently skips names, so pass the compiled classes explicitly.
(cd "$WORK/out" && { find "$SERVICE" -maxdepth 1 \
    \( -name 'IPackageManagerProxy*.class' \
       -o -name 'IActivityManagerProxy\$checkPermission.class' \
       -o -name 'IPermissionManagerProxy*.class' \
       -o -name 'NetworkPermissionCompat.class' \) \
    -print; find "$PM" -maxdepth 1 -name 'BPackageManagerService*.class' -print; } \
    | zip -q "$WORK/aar/classes.jar" -@)

# 3. Repack the AAR around the patched classes.jar.
(cd "$WORK/aar" && zip -q -r -X "$WORK/patched.aar" .)
cp "$WORK/patched.aar" "$AAR"

# 4. Fail loudly if the marker strings are missing from the shipped bytecode or if a failed
#    wildcard delete left duplicate entries (zip would read only one of them silently).
unzip -p "$AAR" classes.jar > "$WORK/verify.jar"
dupes=$(unzip -Z1 "$WORK/verify.jar" | sort | uniq -d)
if [ -n "$dupes" ]; then
    echo "error: duplicate entries in classes.jar: $dupes" >&2
    exit 1
fi
verify_marker() {
    local class=$1 marker=$2 found
    # Capture first: grep -q would exit early and pipefail would turn that SIGPIPE into a failure.
    found=$(unzip -p "$WORK/verify.jar" "$class" | strings)
    case "$found" in
        *"$marker"*) ;;
        *) echo "error: $class does not contain expected marker ($marker)" >&2; exit 1 ;;
    esac
}
verify_marker "$SERVICE/IPackageManagerProxy.class" "isTargetNetworkPermission"
verify_marker "$SERVICE/IPackageManagerProxy\$CheckSelfPermission.class" "access\$000"
verify_marker "$SERVICE/IActivityManagerProxy\$checkPermission.class" "INTERNET"
verify_marker "$SERVICE/IPermissionManagerProxy\$CheckPermission.class" "checkPermission"
verify_marker "$SERVICE/IPermissionManagerProxy.class" "android.permission.INTERNET"
verify_marker "$PM/BPackageManagerService.class" "rebindPackageExtras"
verify_marker "$PM/BPackageManagerService.class" "filterResolvedActivities"

echo "patched $AAR ($(stat -c %s "$AAR") bytes)"
