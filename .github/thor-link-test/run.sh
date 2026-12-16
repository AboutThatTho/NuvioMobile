#!/bin/bash
# Runs the Thor Link core tests on a plain JVM, with the Kotlin compiler that ships inside Gradle
# (no downloads, and none of the app's other tests). Usage: run.sh <ThorLinkCore.kt> <ThorLinkCoreTest.kt>
set -euo pipefail
CORE=$1
TEST=$2
HERE=$(cd "$(dirname "$0")" && pwd)
LIB=${GRADLE_LIB:-$(find "$HOME/.gradle/wrapper/dists" -type d -path '*/gradle-*/lib' -prune 2>/dev/null | head -1)}
if [ -z "$LIB" ]; then echo "::error::No Gradle distribution found to compile the Thor Link tests"; exit 1; fi
pick() { ls "$LIB"/$1 2>/dev/null | head -1; }
STDLIB=$(pick 'kotlin-stdlib-[0-9]*.jar')
SER_CORE=$(pick 'kotlinx-serialization-core-jvm-*.jar')
SER_JSON=$(pick 'kotlinx-serialization-json-jvm-*.jar')
for j in "$STDLIB" "$SER_CORE" "$SER_JSON"; do
  if [ -z "$j" ]; then echo "::error::Gradle at $LIB lacks a jar the Thor Link tests need"; ls "$LIB" | grep -i kotlin; exit 1; fi
done
RT="$STDLIB:$SER_CORE:$SER_JSON"
OUT=$(mktemp -d)
java -cp "$LIB/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -nowarn -Xallow-kotlin-package \
  -cp "$RT" -d "$OUT" "$CORE" "$TEST" "$HERE/KotlinTest.kt" "$HERE/Runner.kt"
java -cp "$OUT:$RT" RunnerKt com.nuvio.thorlink.ThorLinkCoreTest
