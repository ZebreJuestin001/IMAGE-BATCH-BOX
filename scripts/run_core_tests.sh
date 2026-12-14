#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/.core-test-classes"
rm -rf "$OUT"
mkdir -p "$OUT"
find "$ROOT/core/src/main/java" "$ROOT/core/src/test/java" -name '*.java' -print0 \
  | xargs -0 javac --release 11 -d "$OUT"
java -cp "$OUT" com.imagebatchbox.core.CoreSelfTest
rm -rf "$OUT"
