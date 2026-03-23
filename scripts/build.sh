#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="$ROOT_DIR/.deps/tools/jdk/jdk-25.0.2.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"

"$ROOT_DIR/scripts/generate-bindings.sh"
"$ROOT_DIR/scripts/build-shaders.sh"

mkdir -p "$ROOT_DIR/target/classes"
find "$ROOT_DIR/src/generated/java" "$ROOT_DIR/src/main/java" -name '*.java' | sort > "$ROOT_DIR/target/sources.txt"
javac --release 25 -d "$ROOT_DIR/target/classes" @"$ROOT_DIR/target/sources.txt"
rsync -a "$ROOT_DIR/src/main/resources/" "$ROOT_DIR/target/classes/"
