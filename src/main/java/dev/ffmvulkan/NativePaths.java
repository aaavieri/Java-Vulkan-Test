package dev.ffmvulkan;

import java.nio.file.Files;
import java.nio.file.Path;

final class NativePaths {
    private static final Path ROOT = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();

    private NativePaths() {
    }

    static Path root() {
        return ROOT;
    }

    static Path localJdkHome() {
        return ROOT.resolve(".deps/tools/jdk/jdk-25.0.2.jdk/Contents/Home");
    }

    static Path jextractHome() {
        return ROOT.resolve(".deps/tools/jextract/jextract-25");
    }

    static Path vulkanSdkHome() {
        return ROOT.resolve(".deps/tools/vulkan-sdk/macOS");
    }

    static Path vulkanLibrary() {
        return vulkanSdkHome().resolve("lib/libvulkan.dylib");
    }

    static Path glfwLibrary() {
        return ROOT.resolve(".deps/build/glfw/src/libglfw.dylib");
    }

    static Path glslc() {
        return vulkanSdkHome().resolve("bin/glslc");
    }

    static void verify() {
        requireFile(vulkanLibrary(), "Missing Vulkan library. Run scripts/build.sh after provisioning the SDK.");
        requireFile(glfwLibrary(), "Missing GLFW library. Build GLFW first.");
    }

    private static void requireFile(Path path, String message) {
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException(message + " Expected file: " + path);
        }
    }
}
