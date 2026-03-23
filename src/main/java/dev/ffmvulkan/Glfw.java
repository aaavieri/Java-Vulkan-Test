package dev.ffmvulkan;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class Glfw {
    static final int GLFW_FALSE = 0;
    static final int GLFW_TRUE = 1;
    static final int GLFW_CLIENT_API = 0x00022001;
    static final int GLFW_NO_API = 0;
    static final int GLFW_RESIZABLE = 0x00020003;
    static final int GLFW_VISIBLE = 0x00020004;

    private static final Arena ARENA = Arena.ofShared();
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup LOOKUP = SymbolLookup.libraryLookup(glfwPath(), ARENA);

    private static final MethodHandle GLFW_INIT = downcall("glfwInit",
        FunctionDescriptor.of(ValueLayout.JAVA_INT));
    private static final MethodHandle GLFW_TERMINATE = downcall("glfwTerminate",
        FunctionDescriptor.ofVoid());
    private static final MethodHandle GLFW_VULKAN_SUPPORTED = downcall("glfwVulkanSupported",
        FunctionDescriptor.of(ValueLayout.JAVA_INT));
    private static final MethodHandle GLFW_WINDOW_HINT = downcall("glfwWindowHint",
        FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
    private static final MethodHandle GLFW_CREATE_WINDOW = downcall("glfwCreateWindow",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle GLFW_DESTROY_WINDOW = downcall("glfwDestroyWindow",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
    private static final MethodHandle GLFW_WINDOW_SHOULD_CLOSE = downcall("glfwWindowShouldClose",
        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle GLFW_POLL_EVENTS = downcall("glfwPollEvents",
        FunctionDescriptor.ofVoid());
    private static final MethodHandle GLFW_GET_FRAMEBUFFER_SIZE = downcall("glfwGetFramebufferSize",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle GLFW_GET_REQUIRED_INSTANCE_EXTENSIONS = downcall(
        "glfwGetRequiredInstanceExtensions",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle GLFW_CREATE_WINDOW_SURFACE = downcall("glfwCreateWindowSurface",
        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
            ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle GLFW_GET_ERROR = downcall("glfwGetError",
        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

    private Glfw() {
    }

    static int init() {
        return invokeInt(GLFW_INIT);
    }

    static void terminate() {
        invokeVoid(GLFW_TERMINATE);
    }

    static boolean vulkanSupported() {
        return invokeInt(GLFW_VULKAN_SUPPORTED) == GLFW_TRUE;
    }

    static void windowHint(int hint, int value) {
        invokeVoid(GLFW_WINDOW_HINT, hint, value);
    }

    static MemorySegment createWindow(int width, int height, String title, Arena arena) {
        MemorySegment nativeTitle = arena.allocateFrom(title);
        return invokeAddress(GLFW_CREATE_WINDOW, width, height, nativeTitle, MemorySegment.NULL, MemorySegment.NULL);
    }

    static void destroyWindow(MemorySegment window) {
        invokeVoid(GLFW_DESTROY_WINDOW, window);
    }

    static boolean windowShouldClose(MemorySegment window) {
        return invokeInt(GLFW_WINDOW_SHOULD_CLOSE, window) == GLFW_TRUE;
    }

    static void pollEvents() {
        invokeVoid(GLFW_POLL_EVENTS);
    }

    static FramebufferSize getFramebufferSize(MemorySegment window, Arena arena) {
        MemorySegment width = arena.allocate(ValueLayout.JAVA_INT);
        MemorySegment height = arena.allocate(ValueLayout.JAVA_INT);
        invokeVoid(GLFW_GET_FRAMEBUFFER_SIZE, window, width, height);
        return new FramebufferSize(width.get(ValueLayout.JAVA_INT, 0), height.get(ValueLayout.JAVA_INT, 0));
    }

    static List<String> getRequiredInstanceExtensions(Arena arena) {
        MemorySegment count = arena.allocate(ValueLayout.JAVA_INT);
        MemorySegment ptr = invokeAddress(GLFW_GET_REQUIRED_INSTANCE_EXTENSIONS, count);
        int extensionCount = count.get(ValueLayout.JAVA_INT, 0);
        MemorySegment entries = ptr.reinterpret((long) extensionCount * ValueLayout.ADDRESS.byteSize());
        List<String> extensions = new ArrayList<>(extensionCount);
        for (int i = 0; i < extensionCount; i++) {
            MemorySegment entry = entries.getAtIndex(ValueLayout.ADDRESS, i);
            extensions.add(entry.reinterpret(256).getString(0));
        }
        return extensions;
    }

    static int createWindowSurface(MemorySegment instance, MemorySegment window, MemorySegment surfaceOut) {
        return invokeInt(GLFW_CREATE_WINDOW_SURFACE, instance, window, MemorySegment.NULL, surfaceOut);
    }

    static String lastError(Arena arena) {
        MemorySegment descriptionPtr = arena.allocate(ValueLayout.ADDRESS);
        int code = invokeInt(GLFW_GET_ERROR, descriptionPtr);
        MemorySegment cString = descriptionPtr.get(ValueLayout.ADDRESS, 0);
        if (code == 0 || cString.equals(MemorySegment.NULL)) {
            return "GLFW error code " + code;
        }
        return "GLFW error code " + code + ": " + cString.getString(0);
    }

    private static Path glfwPath() {
        Path path = NativePaths.glfwLibrary();
        System.load(path.toAbsolutePath().toString());
        return path;
    }

    private static MethodHandle downcall(String symbol, FunctionDescriptor descriptor) {
        return LINKER.downcallHandle(LOOKUP.find(symbol).orElseThrow(() ->
            new IllegalStateException("Missing GLFW symbol: " + symbol)), descriptor);
    }

    private static void invokeVoid(MethodHandle handle, Object... args) {
        try {
            handle.invokeWithArguments(args);
        } catch (Throwable t) {
            throw new VulkanException("GLFW call failed", t);
        }
    }

    private static int invokeInt(MethodHandle handle, Object... args) {
        try {
            return (int) handle.invokeWithArguments(args);
        } catch (Throwable t) {
            throw new VulkanException("GLFW call failed", t);
        }
    }

    private static MemorySegment invokeAddress(MethodHandle handle, Object... args) {
        try {
            return (MemorySegment) handle.invokeWithArguments(args);
        } catch (Throwable t) {
            throw new VulkanException("GLFW call failed", t);
        }
    }

    record FramebufferSize(int width, int height) {
    }
}
