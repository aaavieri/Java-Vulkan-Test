#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
OUTPUT_DIR="$ROOT_DIR/src/generated/java"
HEADER_DIR="$ROOT_DIR/.tmp/jextract"
JEXTRACT="$ROOT_DIR/.deps/tools/jextract/jextract-25/bin/jextract"
VULKAN_INCLUDE="$ROOT_DIR/.deps/tools/vulkan-sdk/macOS/include"
VULKAN_LIB="$ROOT_DIR/.deps/tools/vulkan-sdk/macOS/lib/libvulkan.dylib"

mkdir -p "$OUTPUT_DIR" "$HEADER_DIR"
cat > "$HEADER_DIR/vulkan_wrapper.h" <<'EOF'
#include <vulkan/vulkan.h>
EOF

rm -rf "$OUTPUT_DIR/dev/ffmvulkan/vk"
"$JEXTRACT" \
  -I "$VULKAN_INCLUDE" \
  -l ":$VULKAN_LIB" \
  --target-package dev.ffmvulkan.vk \
  --header-class-name Vulkan \
  --output "$OUTPUT_DIR" \
  "$HEADER_DIR/vulkan_wrapper.h"
