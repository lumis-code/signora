#!/usr/bin/env bash
# Пересобрать «золотые» файлы iOS из Android-кода (app/ только читается).
# Нужны: JDK, kotlinc (KOTLINC=путь), jar-ы kotlinx-serialization-json и -core (SER_JSON, SER_CORE).
# Запускать после любой правки логики уроков, XP или правил на Android.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
SRC="$ROOT/app/src/main/kotlin/com/signora/app"
OUT="$ROOT/ios/Packages/SignifyCore/Tests/SignifyCoreTests/Golden"
BUILD="$(mktemp -d)"
KOTLINC="${KOTLINC:-kotlinc}"
CP="$SER_JSON:$SER_CORE"
PLUGIN="$(dirname "$(command -v "$KOTLINC")")/../lib/kotlinx-serialization-compiler-plugin.jar"
"$KOTLINC" -nowarn -Xplugin="$PLUGIN" -cp "$CP" -d "$BUILD" \
  $(find "$SRC/domain" -name '*.kt') \
  "$SRC/data/content/ContentParser.kt" "$SRC/data/content/VocabularyParser.kt" "$SRC/recognition/RecognitionCoverage.kt" \
  "$ROOT/ios/tools/golden/GoldenExport.kt"
KOTLIN_HOME="$(dirname "$(command -v "$KOTLINC")")/.."
java -cp "$BUILD:$CP:$KOTLIN_HOME/lib/kotlin-stdlib.jar" golden.GoldenExportKt "$ROOT" "$OUT"
echo "Готово: $OUT"
ls -la "$OUT"
