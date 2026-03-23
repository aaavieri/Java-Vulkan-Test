#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="$ROOT_DIR/.deps/tools/jdk/jdk-25.0.2.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
export VULKAN_SDK="$ROOT_DIR/.deps/tools/vulkan-sdk/macOS"
export DYLD_LIBRARY_PATH="$ROOT_DIR/.deps/tools/vulkan-sdk/macOS/lib"
export VK_LAYER_PATH="$ROOT_DIR/.deps/tools/vulkan-sdk/macOS/share/vulkan/explicit_layer.d"
export VK_DRIVER_FILES="$ROOT_DIR/.deps/tools/vulkan-sdk/macOS/share/vulkan/icd.d/MoltenVK_icd.json"

"$ROOT_DIR/scripts/build.sh"

exec java \
  -XstartOnFirstThread \
  --enable-native-access=ALL-UNNAMED \
  -Djava.awt.headless=true \
  -cp "$ROOT_DIR/target/classes" \
  dev.ffmvulkan.VulkanTriangleApp
