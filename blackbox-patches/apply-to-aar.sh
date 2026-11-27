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

# 1. Compile the full replacement proxies against the prebuilt engine and the platform jar.
"$JAVAC" -source 8 -target 8 -nowarn -bootclasspath "$ANDROID_JAR" \
    -cp "$WORK/aar/classes.jar" -d "$WORK/out" \
    "$ROOT/blackbox-patches/src/top/niunaijun/blackbox/fake/service/IPackageManagerProxy.java" \
    "$ROOT/blackbox-patches/hooks/IActivityManagerProxy.java"

# 2. Swap in the new classes. The ActivityManager hook is a single inner class the proxy
#    discovers through @ProxyMethod, so the rest of that proxy stays exactly as shipped.
SERVICE=top/niunaijun/blackbox/fake/service
(cd "$WORK/aar" && zip -q -d classes.jar \
    "$SERVICE/IPackageManagerProxy*.class" \
    "$SERVICE/IActivityManagerProxy\$checkPermission.class")
# zip's own wildcard handling silently skips names, so pass the compiled classes explicitly.
(cd "$WORK/out" && find "$SERVICE" -maxdepth 1 \
    \( -name 'IPackageManagerProxy*.class' -o -name 'IActivityManagerProxy\$checkPermission.class' \) \
    -print | zip -q "$WORK/aar/classes.jar" -@)

# 3. Repack the AAR around the patched classes.jar.
(cd "$WORK/aar" && zip -q -r -X "$WORK/patched.aar" .)
cp "$WORK/patched.aar" "$AAR"

# 4. Fail loudly if the marker strings are missing from the shipped bytecode.
unzip -p "$AAR" classes.jar > "$WORK/verify.jar"
for probe in "IPackageManagerProxy\$CheckSelfPermission.class" "IActivityManagerProxy\$checkPermission.class"; do
    unzip -p "$WORK/verify.jar" "$SERVICE/$probe" | strings | grep -qi "granting INTERNET" \
        || { echo "error: $probe does not contain the INTERNET grant" >&2; exit 1; }
done

echo "patched $AAR ($(stat -c %s "$AAR") bytes)"
