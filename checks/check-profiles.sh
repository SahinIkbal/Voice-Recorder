#!/usr/bin/env bash
# Run after assembleFossRelease with a JDK on PATH.
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -f "$tmp/Build.java" "$tmp/Check.class" "$tmp/android/os/Build.class"; rmdir "$tmp/android/os" "$tmp/android" "$tmp"' EXIT
classes=app/build/intermediates/built_in_kotlinc/fossRelease/compileFossReleaseKotlin/classes
stdlib=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib" -name 'kotlin-stdlib-[0-9]*.jar' | sort -V | tail -1)
echo 'package android.os; public class Build { public static String MODEL = "Test/Phone"; }' > "$tmp/Build.java"
export CLASSPATH="$tmp:$classes:$stdlib"
javac -d "$tmp" "$tmp/Build.java" checks/Check.java
java Check
# Desktop Java tolerates a stray closing brace in a regex. Android ICU rejects it.
# Keep the formatter literal even when the desktop input/output cases all pass.
bytecode=$(javap -classpath "$CLASSPATH" -c -p org.fossify.voicerecorder.helpers.Naming)
if grep -Eq 'kotlin/text/Regex|java/util/regex/Pattern' <<< "$bytecode"; then
    echo "Filename expansion must not compile regex patterns" >&2
    exit 1
fi
echo "Literal filename expansion verified"
