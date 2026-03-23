package dev.ffmvulkan;

final class VulkanException extends RuntimeException {
    VulkanException(String message) {
        super(message);
    }

    VulkanException(String message, Throwable cause) {
        super(message, cause);
    }
}
