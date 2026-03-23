#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
GLSLC="$ROOT_DIR/.deps/tools/vulkan-sdk/macOS/bin/glslc"
SHADER_DIR="$ROOT_DIR/src/main/resources/shaders"

"$GLSLC" "$SHADER_DIR/triangle.vert" -o "$SHADER_DIR/triangle.vert.spv"
"$GLSLC" "$SHADER_DIR/triangle.frag" -o "$SHADER_DIR/triangle.frag.spv"
"$GLSLC" "$SHADER_DIR/text.vert" -o "$SHADER_DIR/text.vert.spv"
"$GLSLC" "$SHADER_DIR/text.frag" -o "$SHADER_DIR/text.frag.spv"
