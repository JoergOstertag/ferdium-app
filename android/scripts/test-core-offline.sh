#!/usr/bin/env bash
# Kompiliert und testet das core-Modul OHNE Internet/Gradle-Plugins,
# nur mit dem Kotlin-Compiler, der in einer lokalen Gradle-Installation steckt.
# Normalfall ist `./gradlew :core:test` – dieses Skript ist der Notbehelf
# für abgeschottete Umgebungen. Aufruf: scripts/test-core-offline.sh [GRADLE_HOME]
set -euo pipefail
GH="${1:-${GRADLE_HOME:-/opt/gradle-8.14.3}}"
L="$GH/lib"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$(mktemp -d)"
CP_COMPILER="$L/kotlin-compiler-embeddable-2.0.21.jar:$L/kotlin-stdlib-2.0.21.jar:$L/kotlin-script-runtime-2.0.21.jar:$L/kotlin-reflect-2.0.21.jar:$L/kotlin-daemon-embeddable-2.0.21.jar:$L/trove4j-1.0.20200330.jar:$L/annotations-24.0.1.jar:$L/kotlinx-coroutines-core-jvm-1.6.4.jar"
LIBS="$L/kotlin-stdlib-2.0.21.jar:$L/kotlinx-serialization-core-jvm-1.6.2.jar:$L/kotlinx-serialization-json-jvm-1.6.2.jar:$L/junit-4.13.2.jar:$L/hamcrest-core-1.3.jar"
# ZXing (QR-Erkennung) liegt nicht in der Gradle-Distribution: aus dem
# Gradle-Cache nehmen oder per ZXING_JAR angeben (Maven Central: com.google.zxing:core:3.5.3).
ZX="${ZXING_JAR:-$(find "$HOME/.gradle/caches" -name 'core-3.5.3.jar' -path '*zxing*' 2>/dev/null | head -1)}"
[ -f "$ZX" ] || { echo "ZXing-JAR fehlt: ZXING_JAR=/pfad/core-3.5.3.jar setzen" >&2; exit 1; }
LIBS="$LIBS:$ZX"
kc() { java -Xmx1g -cp "$CP_COMPILER" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 "$@"; }
echo "== kompiliere core =="
kc -cp "$LIBS" -d "$OUT/main" $(find "$ROOT/core/src/main/kotlin" -name '*.kt')
cp -r "$ROOT/core/src/main/resources/." "$OUT/main/"
echo "== kompiliere Tests =="
kc -cp "$LIBS:$OUT/main" -Xfriend-paths="$OUT/main" -d "$OUT/test" $(find "$ROOT/core/src/test/kotlin" -name '*.kt')
echo "== starte Tests =="
CLASSES=$(cd "$OUT/test" && find . -name '*Test.class' | sed 's#^\./##; s#\.class$##; s#/#.#g' | tr '\n' ' ')
java -cp "$LIBS:$OUT/main:$OUT/test" org.junit.runner.JUnitCore $CLASSES
