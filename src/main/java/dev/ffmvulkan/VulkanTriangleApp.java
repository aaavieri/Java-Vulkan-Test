package dev.ffmvulkan;

import dev.ffmvulkan.vk.*;
import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static dev.ffmvulkan.vk.Vulkan.*;

final class VulkanTriangleApp {
    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 720;
    private static final int MAX_FRAMES_IN_FLIGHT = 2;
    private static final long UINT64_MAX = -1L;
    private static final String WINDOW_TITLE = "Java FFM Vulkan Triangle";
    private static final String OVERLAY_TEXT =
        "我是 GPT-5 Codex 模型\n我完成了 Vulkan + GLFW + Java FFM 画三角形，哈哈哈。";

    private static final float[] TRIANGLE_VERTICES = {
        -0.78f, -0.55f, 1.00f, 0.28f, 0.20f,
        -0.18f, -0.55f, 0.18f, 0.78f, 0.95f,
        -0.48f,  0.28f, 0.98f, 0.88f, 0.22f
    };

    private final Arena arena = Arena.ofShared();

    private MemorySegment window = MemorySegment.NULL;
    private MemorySegment instance = MemorySegment.NULL;
    private MemorySegment surface = MemorySegment.NULL;
    private MemorySegment physicalDevice = MemorySegment.NULL;
    private MemorySegment device = MemorySegment.NULL;
    private MemorySegment graphicsQueue = MemorySegment.NULL;
    private MemorySegment presentQueue = MemorySegment.NULL;
    private int graphicsQueueFamily = -1;
    private int presentQueueFamily = -1;

    private MemorySegment commandPool = MemorySegment.NULL;

    private MemorySegment triangleVertexBuffer = MemorySegment.NULL;
    private MemorySegment triangleVertexMemory = MemorySegment.NULL;

    private TextBitmap.Bitmap textBitmap;
    private MemorySegment textVertexBuffer = MemorySegment.NULL;
    private MemorySegment textVertexMemory = MemorySegment.NULL;
    private MemorySegment textImage = MemorySegment.NULL;
    private MemorySegment textImageMemory = MemorySegment.NULL;
    private MemorySegment textImageView = MemorySegment.NULL;
    private MemorySegment textSampler = MemorySegment.NULL;

    private MemorySegment descriptorSetLayout = MemorySegment.NULL;
    private MemorySegment descriptorPool = MemorySegment.NULL;
    private MemorySegment descriptorSet = MemorySegment.NULL;

    private MemorySegment swapchain = MemorySegment.NULL;
    private int swapchainImageFormat;
    private int swapchainExtentWidth;
    private int swapchainExtentHeight;
    private final List<MemorySegment> swapchainImages = new ArrayList<>();
    private final List<MemorySegment> swapchainImageViews = new ArrayList<>();

    private MemorySegment renderPass = MemorySegment.NULL;
    private MemorySegment trianglePipelineLayout = MemorySegment.NULL;
    private MemorySegment trianglePipeline = MemorySegment.NULL;
    private MemorySegment textPipelineLayout = MemorySegment.NULL;
    private MemorySegment textPipeline = MemorySegment.NULL;
    private final List<MemorySegment> framebuffers = new ArrayList<>();
    private final List<MemorySegment> commandBuffers = new ArrayList<>();

    private final MemorySegment[] imageAvailableSemaphores = new MemorySegment[MAX_FRAMES_IN_FLIGHT];
    private final MemorySegment[] renderFinishedSemaphores = new MemorySegment[MAX_FRAMES_IN_FLIGHT];
    private final MemorySegment[] inFlightFences = new MemorySegment[MAX_FRAMES_IN_FLIGHT];
    private int currentFrame;

    public static void main(String[] args) {
        new VulkanTriangleApp().run();
    }

    private void run() {
        NativePaths.verify();
        try {
            initWindow();
            initVulkan();
            mainLoop();
        } finally {
            cleanup();
        }
    }

    private void initWindow() {
        if (Glfw.init() != Glfw.GLFW_TRUE) {
            try (Arena local = Arena.ofConfined()) {
                throw new VulkanException("glfwInit failed: " + Glfw.lastError(local));
            }
        }
        if (!Glfw.vulkanSupported()) {
            throw new VulkanException("GLFW reports that Vulkan is not supported on this system.");
        }

        Glfw.windowHint(Glfw.GLFW_CLIENT_API, Glfw.GLFW_NO_API);
        Glfw.windowHint(Glfw.GLFW_RESIZABLE, Glfw.GLFW_TRUE);
        try (Arena local = Arena.ofConfined()) {
            window = Glfw.createWindow(WINDOW_WIDTH, WINDOW_HEIGHT, WINDOW_TITLE, local);
        }
        if (isNull(window)) {
            try (Arena local = Arena.ofConfined()) {
                throw new VulkanException("Failed to create GLFW window: " + Glfw.lastError(local));
            }
        }
    }

    private void initVulkan() {
        createInstance();
        createSurface();
        pickPhysicalDevice();
        createLogicalDevice();
        createCommandPool();
        createTriangleVertexBuffer();
        createTextResources();
        createDescriptorSetLayout();
        createDescriptorSet();
        recreateSwapchain();
        createSyncObjects();
    }

    private void mainLoop() {
        while (!Glfw.windowShouldClose(window)) {
            Glfw.pollEvents();

            try (Arena local = Arena.ofConfined()) {
                Glfw.FramebufferSize size = Glfw.getFramebufferSize(window, local);
                if (size.width() == 0 || size.height() == 0) {
                    continue;
                }
                if (size.width() != swapchainExtentWidth || size.height() != swapchainExtentHeight) {
                    recreateSwapchain();
                }
            }

            drawFrame();
        }

        if (!isNull(device)) {
            check(vkDeviceWaitIdle(device), "vkDeviceWaitIdle");
        }
    }

    private void createInstance() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment appInfo = VkApplicationInfo.allocate(local);
            VkApplicationInfo.sType(appInfo, VK_STRUCTURE_TYPE_APPLICATION_INFO());
            VkApplicationInfo.pApplicationName(appInfo, local.allocateFrom(WINDOW_TITLE));
            VkApplicationInfo.applicationVersion(appInfo, 1);
            VkApplicationInfo.pEngineName(appInfo, local.allocateFrom("GPT-5 Codex"));
            VkApplicationInfo.engineVersion(appInfo, 1);
            VkApplicationInfo.apiVersion(appInfo, VK_API_VERSION_1_0());

            List<String> extensions = new ArrayList<>(Glfw.getRequiredInstanceExtensions(local));
            String portabilityEnumeration = VK_KHR_PORTABILITY_ENUMERATION_EXTENSION_NAME().getString(0);
            if (!extensions.contains(portabilityEnumeration)) {
                extensions.add(portabilityEnumeration);
            }

            MemorySegment instanceExtensions = allocateCStringArray(extensions, local);

            MemorySegment createInfo = VkInstanceCreateInfo.allocate(local);
            VkInstanceCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO());
            VkInstanceCreateInfo.flags(createInfo, VK_INSTANCE_CREATE_ENUMERATE_PORTABILITY_BIT_KHR());
            VkInstanceCreateInfo.pApplicationInfo(createInfo, appInfo);
            VkInstanceCreateInfo.enabledLayerCount(createInfo, 0);
            VkInstanceCreateInfo.ppEnabledLayerNames(createInfo, MemorySegment.NULL);
            VkInstanceCreateInfo.enabledExtensionCount(createInfo, extensions.size());
            VkInstanceCreateInfo.ppEnabledExtensionNames(createInfo, instanceExtensions);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateInstance(createInfo, MemorySegment.NULL, out), "vkCreateInstance");
            instance = out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void createSurface() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(Glfw.createWindowSurface(instance, window, out), "glfwCreateWindowSurface");
            surface = out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void pickPhysicalDevice() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment count = local.allocate(ValueLayout.JAVA_INT);
            check(vkEnumeratePhysicalDevices(instance, count, MemorySegment.NULL), "vkEnumeratePhysicalDevices(count)");
            int deviceCount = count.get(ValueLayout.JAVA_INT, 0);
            if (deviceCount == 0) {
                throw new VulkanException("No Vulkan physical device is available.");
            }

            MemorySegment devices = local.allocate(MemoryLayout.sequenceLayout(deviceCount, ValueLayout.ADDRESS));
            check(vkEnumeratePhysicalDevices(instance, count, devices), "vkEnumeratePhysicalDevices(devices)");
            for (int i = 0; i < deviceCount; i++) {
                MemorySegment candidate = devices.getAtIndex(ValueLayout.ADDRESS, i);
                QueueFamilyIndices indices = findQueueFamilies(candidate);
                if (indices.complete() && checkDeviceExtensionSupport(candidate) && querySwapchainSupport(candidate, local).usable()) {
                    physicalDevice = candidate;
                    graphicsQueueFamily = indices.graphicsFamily();
                    presentQueueFamily = indices.presentFamily();
                    return;
                }
            }
        }

        throw new VulkanException("Failed to find a suitable Vulkan physical device.");
    }

    private void createLogicalDevice() {
        try (Arena local = Arena.ofConfined()) {
            Set<Integer> uniqueFamilies = new LinkedHashSet<>();
            uniqueFamilies.add(graphicsQueueFamily);
            uniqueFamilies.add(presentQueueFamily);

            MemorySegment queueInfos = VkDeviceQueueCreateInfo.allocateArray(uniqueFamilies.size(), local);
            int queueInfoIndex = 0;
            for (int queueFamily : uniqueFamilies) {
                MemorySegment queueInfo = VkDeviceQueueCreateInfo.asSlice(queueInfos, queueInfoIndex++);
                MemorySegment priority = local.allocate(ValueLayout.JAVA_FLOAT);
                priority.set(ValueLayout.JAVA_FLOAT, 0, 1.0f);

                VkDeviceQueueCreateInfo.sType(queueInfo, VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO());
                VkDeviceQueueCreateInfo.queueFamilyIndex(queueInfo, queueFamily);
                VkDeviceQueueCreateInfo.queueCount(queueInfo, 1);
                VkDeviceQueueCreateInfo.pQueuePriorities(queueInfo, priority);
            }

            MemorySegment deviceFeatures = VkPhysicalDeviceFeatures.allocate(local);

            List<String> deviceExtensions = requiredDeviceExtensions();
            MemorySegment extensionNames = allocateCStringArray(deviceExtensions, local);

            MemorySegment createInfo = VkDeviceCreateInfo.allocate(local);
            VkDeviceCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO());
            VkDeviceCreateInfo.queueCreateInfoCount(createInfo, uniqueFamilies.size());
            VkDeviceCreateInfo.pQueueCreateInfos(createInfo, queueInfos);
            VkDeviceCreateInfo.enabledLayerCount(createInfo, 0);
            VkDeviceCreateInfo.ppEnabledLayerNames(createInfo, MemorySegment.NULL);
            VkDeviceCreateInfo.enabledExtensionCount(createInfo, deviceExtensions.size());
            VkDeviceCreateInfo.ppEnabledExtensionNames(createInfo, extensionNames);
            VkDeviceCreateInfo.pEnabledFeatures(createInfo, deviceFeatures);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateDevice(physicalDevice, createInfo, MemorySegment.NULL, out), "vkCreateDevice");
            device = out.get(ValueLayout.ADDRESS, 0);

            MemorySegment graphicsQueueOut = local.allocate(ValueLayout.ADDRESS);
            vkGetDeviceQueue(device, graphicsQueueFamily, 0, graphicsQueueOut);
            graphicsQueue = graphicsQueueOut.get(ValueLayout.ADDRESS, 0);

            MemorySegment presentQueueOut = local.allocate(ValueLayout.ADDRESS);
            vkGetDeviceQueue(device, presentQueueFamily, 0, presentQueueOut);
            presentQueue = presentQueueOut.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void createCommandPool() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment createInfo = VkCommandPoolCreateInfo.allocate(local);
            VkCommandPoolCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO());
            VkCommandPoolCreateInfo.flags(createInfo, VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT());
            VkCommandPoolCreateInfo.queueFamilyIndex(createInfo, graphicsQueueFamily);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateCommandPool(device, createInfo, MemorySegment.NULL, out), "vkCreateCommandPool");
            commandPool = out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void createTriangleVertexBuffer() {
        long size = (long) TRIANGLE_VERTICES.length * Float.BYTES;
        BufferAllocation allocation = createBuffer(size,
            VK_BUFFER_USAGE_VERTEX_BUFFER_BIT(),
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT() | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT());
        triangleVertexBuffer = allocation.buffer();
        triangleVertexMemory = allocation.memory();
        writeFloatArray(triangleVertexMemory, TRIANGLE_VERTICES);
    }

    private void createTextResources() {
        textBitmap = TextBitmap.create(OVERLAY_TEXT);
        long imageSize = (long) textBitmap.rgba().length;

        BufferAllocation staging = createBuffer(imageSize,
            VK_BUFFER_USAGE_TRANSFER_SRC_BIT(),
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT() | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT());
        writeBytes(staging.memory(), textBitmap.rgba(), imageSize);

        ImageAllocation image = createImage(textBitmap.width(), textBitmap.height(),
            VK_FORMAT_R8G8B8A8_UNORM(),
            VK_IMAGE_TILING_OPTIMAL(),
            VK_IMAGE_USAGE_TRANSFER_DST_BIT() | VK_IMAGE_USAGE_SAMPLED_BIT(),
            VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT());
        textImage = image.image();
        textImageMemory = image.memory();

        transitionImageLayout(textImage, VK_FORMAT_R8G8B8A8_UNORM(),
            VK_IMAGE_LAYOUT_UNDEFINED(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL());
        copyBufferToImage(staging.buffer(), textImage, textBitmap.width(), textBitmap.height());
        transitionImageLayout(textImage, VK_FORMAT_R8G8B8A8_UNORM(),
            VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL(), VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL());

        destroyBuffer(staging.buffer(), staging.memory());

        textImageView = createImageView(textImage, VK_FORMAT_R8G8B8A8_UNORM());
        createTextSampler();
    }

    private void createTextSampler() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment createInfo = VkSamplerCreateInfo.allocate(local);
            VkSamplerCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO());
            VkSamplerCreateInfo.magFilter(createInfo, VK_FILTER_LINEAR());
            VkSamplerCreateInfo.minFilter(createInfo, VK_FILTER_LINEAR());
            VkSamplerCreateInfo.addressModeU(createInfo, VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE());
            VkSamplerCreateInfo.addressModeV(createInfo, VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE());
            VkSamplerCreateInfo.addressModeW(createInfo, VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE());
            VkSamplerCreateInfo.anisotropyEnable(createInfo, VK_FALSE());
            VkSamplerCreateInfo.maxAnisotropy(createInfo, 1.0f);
            VkSamplerCreateInfo.borderColor(createInfo, VK_BORDER_COLOR_INT_OPAQUE_BLACK());
            VkSamplerCreateInfo.unnormalizedCoordinates(createInfo, VK_FALSE());
            VkSamplerCreateInfo.compareEnable(createInfo, VK_FALSE());
            VkSamplerCreateInfo.compareOp(createInfo, VK_COMPARE_OP_ALWAYS());
            VkSamplerCreateInfo.mipmapMode(createInfo, VK_SAMPLER_MIPMAP_MODE_LINEAR());
            VkSamplerCreateInfo.mipLodBias(createInfo, 0.0f);
            VkSamplerCreateInfo.minLod(createInfo, 0.0f);
            VkSamplerCreateInfo.maxLod(createInfo, 0.0f);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateSampler(device, createInfo, MemorySegment.NULL, out), "vkCreateSampler");
            textSampler = out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void createDescriptorSetLayout() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment binding = VkDescriptorSetLayoutBinding.allocate(local);
            VkDescriptorSetLayoutBinding.binding(binding, 0);
            VkDescriptorSetLayoutBinding.descriptorType(binding, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER());
            VkDescriptorSetLayoutBinding.descriptorCount(binding, 1);
            VkDescriptorSetLayoutBinding.stageFlags(binding, VK_SHADER_STAGE_FRAGMENT_BIT());
            VkDescriptorSetLayoutBinding.pImmutableSamplers(binding, MemorySegment.NULL);

            MemorySegment createInfo = VkDescriptorSetLayoutCreateInfo.allocate(local);
            VkDescriptorSetLayoutCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO());
            VkDescriptorSetLayoutCreateInfo.bindingCount(createInfo, 1);
            VkDescriptorSetLayoutCreateInfo.pBindings(createInfo, binding);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateDescriptorSetLayout(device, createInfo, MemorySegment.NULL, out), "vkCreateDescriptorSetLayout");
            descriptorSetLayout = out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void createDescriptorSet() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment poolSize = VkDescriptorPoolSize.allocate(local);
            VkDescriptorPoolSize.type(poolSize, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER());
            VkDescriptorPoolSize.descriptorCount(poolSize, 1);

            MemorySegment poolInfo = VkDescriptorPoolCreateInfo.allocate(local);
            VkDescriptorPoolCreateInfo.sType(poolInfo, VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO());
            VkDescriptorPoolCreateInfo.poolSizeCount(poolInfo, 1);
            VkDescriptorPoolCreateInfo.pPoolSizes(poolInfo, poolSize);
            VkDescriptorPoolCreateInfo.maxSets(poolInfo, 1);

            MemorySegment poolOut = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateDescriptorPool(device, poolInfo, MemorySegment.NULL, poolOut), "vkCreateDescriptorPool");
            descriptorPool = poolOut.get(ValueLayout.ADDRESS, 0);

            MemorySegment setLayouts = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
            setLayouts.setAtIndex(ValueLayout.ADDRESS, 0, descriptorSetLayout);

            MemorySegment allocInfo = VkDescriptorSetAllocateInfo.allocate(local);
            VkDescriptorSetAllocateInfo.sType(allocInfo, VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO());
            VkDescriptorSetAllocateInfo.descriptorPool(allocInfo, descriptorPool);
            VkDescriptorSetAllocateInfo.descriptorSetCount(allocInfo, 1);
            VkDescriptorSetAllocateInfo.pSetLayouts(allocInfo, setLayouts);

            MemorySegment setOut = local.allocate(ValueLayout.ADDRESS);
            check(vkAllocateDescriptorSets(device, allocInfo, setOut), "vkAllocateDescriptorSets");
            descriptorSet = setOut.get(ValueLayout.ADDRESS, 0);

            MemorySegment imageInfo = VkDescriptorImageInfo.allocate(local);
            VkDescriptorImageInfo.imageLayout(imageInfo, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL());
            VkDescriptorImageInfo.imageView(imageInfo, textImageView);
            VkDescriptorImageInfo.sampler(imageInfo, textSampler);

            MemorySegment write = VkWriteDescriptorSet.allocate(local);
            VkWriteDescriptorSet.sType(write, VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET());
            VkWriteDescriptorSet.dstSet(write, descriptorSet);
            VkWriteDescriptorSet.dstBinding(write, 0);
            VkWriteDescriptorSet.dstArrayElement(write, 0);
            VkWriteDescriptorSet.descriptorType(write, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER());
            VkWriteDescriptorSet.descriptorCount(write, 1);
            VkWriteDescriptorSet.pImageInfo(write, imageInfo);

            vkUpdateDescriptorSets(device, 1, write, 0, MemorySegment.NULL);
        }
    }

    private void recreateSwapchain() {
        waitForValidFramebuffer();
        if (!isNull(device)) {
            check(vkDeviceWaitIdle(device), "vkDeviceWaitIdle");
        }

        cleanupSwapchain();
        createSwapchain();
        createImageViews();
        createRenderPass();
        createTrianglePipeline();
        createTextPipeline();
        createFramebuffers();
        createOrUpdateTextVertexBuffer();
        allocateCommandBuffers();
        recordCommandBuffers();
    }

    private void waitForValidFramebuffer() {
        while (true) {
            try (Arena local = Arena.ofConfined()) {
                Glfw.FramebufferSize size = Glfw.getFramebufferSize(window, local);
                if (size.width() > 0 && size.height() > 0) {
                    return;
                }
            }
            Glfw.pollEvents();
        }
    }

    private void createSwapchain() {
        try (Arena local = Arena.ofConfined()) {
            SwapchainSupportDetails support = querySwapchainSupport(physicalDevice, local);
            SurfaceFormatChoice surfaceFormat = chooseSurfaceFormat(support);
            int presentMode = choosePresentMode(support);
            ExtentChoice extent = chooseExtent(support, local);

            int imageCount = VkSurfaceCapabilitiesKHR.minImageCount(support.capabilities()) + 1;
            int maxImageCount = VkSurfaceCapabilitiesKHR.maxImageCount(support.capabilities());
            if (maxImageCount > 0 && imageCount > maxImageCount) {
                imageCount = maxImageCount;
            }

            MemorySegment createInfo = VkSwapchainCreateInfoKHR.allocate(local);
            VkSwapchainCreateInfoKHR.sType(createInfo, VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR());
            VkSwapchainCreateInfoKHR.surface(createInfo, surface);
            VkSwapchainCreateInfoKHR.minImageCount(createInfo, imageCount);
            VkSwapchainCreateInfoKHR.imageFormat(createInfo, surfaceFormat.format());
            VkSwapchainCreateInfoKHR.imageColorSpace(createInfo, surfaceFormat.colorSpace());
            VkSwapchainCreateInfoKHR.imageExtent(createInfo, extent.segment());
            VkSwapchainCreateInfoKHR.imageArrayLayers(createInfo, 1);
            VkSwapchainCreateInfoKHR.imageUsage(createInfo, VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT());

            if (graphicsQueueFamily != presentQueueFamily) {
                MemorySegment queueFamilyIndices = local.allocate(MemoryLayout.sequenceLayout(2, ValueLayout.JAVA_INT));
                queueFamilyIndices.setAtIndex(ValueLayout.JAVA_INT, 0, graphicsQueueFamily);
                queueFamilyIndices.setAtIndex(ValueLayout.JAVA_INT, 1, presentQueueFamily);
                VkSwapchainCreateInfoKHR.imageSharingMode(createInfo, VK_SHARING_MODE_CONCURRENT());
                VkSwapchainCreateInfoKHR.queueFamilyIndexCount(createInfo, 2);
                VkSwapchainCreateInfoKHR.pQueueFamilyIndices(createInfo, queueFamilyIndices);
            } else {
                VkSwapchainCreateInfoKHR.imageSharingMode(createInfo, VK_SHARING_MODE_EXCLUSIVE());
                VkSwapchainCreateInfoKHR.queueFamilyIndexCount(createInfo, 0);
                VkSwapchainCreateInfoKHR.pQueueFamilyIndices(createInfo, MemorySegment.NULL);
            }

            VkSwapchainCreateInfoKHR.preTransform(createInfo, VkSurfaceCapabilitiesKHR.currentTransform(support.capabilities()));
            VkSwapchainCreateInfoKHR.compositeAlpha(createInfo, VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR());
            VkSwapchainCreateInfoKHR.presentMode(createInfo, presentMode);
            VkSwapchainCreateInfoKHR.clipped(createInfo, VK_TRUE());
            VkSwapchainCreateInfoKHR.oldSwapchain(createInfo, MemorySegment.NULL);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateSwapchainKHR(device, createInfo, MemorySegment.NULL, out), "vkCreateSwapchainKHR");
            swapchain = out.get(ValueLayout.ADDRESS, 0);

            MemorySegment swapchainImageCount = local.allocate(ValueLayout.JAVA_INT);
            check(vkGetSwapchainImagesKHR(device, swapchain, swapchainImageCount, MemorySegment.NULL), "vkGetSwapchainImagesKHR(count)");
            int actualImageCount = swapchainImageCount.get(ValueLayout.JAVA_INT, 0);
            MemorySegment images = local.allocate(MemoryLayout.sequenceLayout(actualImageCount, ValueLayout.ADDRESS));
            check(vkGetSwapchainImagesKHR(device, swapchain, swapchainImageCount, images), "vkGetSwapchainImagesKHR(images)");

            swapchainImages.clear();
            for (int i = 0; i < actualImageCount; i++) {
                swapchainImages.add(images.getAtIndex(ValueLayout.ADDRESS, i));
            }

            swapchainImageFormat = surfaceFormat.format();
            swapchainExtentWidth = VkExtent2D.width(extent.segment());
            swapchainExtentHeight = VkExtent2D.height(extent.segment());
        }
    }

    private void createImageViews() {
        swapchainImageViews.clear();
        for (MemorySegment image : swapchainImages) {
            swapchainImageViews.add(createImageView(image, swapchainImageFormat));
        }
    }

    private void createRenderPass() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment colorAttachment = VkAttachmentDescription.allocate(local);
            VkAttachmentDescription.format(colorAttachment, swapchainImageFormat);
            VkAttachmentDescription.samples(colorAttachment, VK_SAMPLE_COUNT_1_BIT());
            VkAttachmentDescription.loadOp(colorAttachment, VK_ATTACHMENT_LOAD_OP_CLEAR());
            VkAttachmentDescription.storeOp(colorAttachment, VK_ATTACHMENT_STORE_OP_STORE());
            VkAttachmentDescription.stencilLoadOp(colorAttachment, VK_ATTACHMENT_LOAD_OP_DONT_CARE());
            VkAttachmentDescription.stencilStoreOp(colorAttachment, VK_ATTACHMENT_STORE_OP_DONT_CARE());
            VkAttachmentDescription.initialLayout(colorAttachment, VK_IMAGE_LAYOUT_UNDEFINED());
            VkAttachmentDescription.finalLayout(colorAttachment, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR());

            MemorySegment attachmentRef = VkAttachmentReference.allocate(local);
            VkAttachmentReference.attachment(attachmentRef, 0);
            VkAttachmentReference.layout(attachmentRef, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL());

            MemorySegment subpass = VkSubpassDescription.allocate(local);
            VkSubpassDescription.pipelineBindPoint(subpass, VK_PIPELINE_BIND_POINT_GRAPHICS());
            VkSubpassDescription.colorAttachmentCount(subpass, 1);
            VkSubpassDescription.pColorAttachments(subpass, attachmentRef);

            MemorySegment dependency = VkSubpassDependency.allocate(local);
            VkSubpassDependency.srcSubpass(dependency, VK_SUBPASS_EXTERNAL());
            VkSubpassDependency.dstSubpass(dependency, 0);
            VkSubpassDependency.srcStageMask(dependency, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT());
            VkSubpassDependency.dstStageMask(dependency, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT());
            VkSubpassDependency.srcAccessMask(dependency, 0);
            VkSubpassDependency.dstAccessMask(dependency, VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT());

            MemorySegment createInfo = VkRenderPassCreateInfo.allocate(local);
            VkRenderPassCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO());
            VkRenderPassCreateInfo.attachmentCount(createInfo, 1);
            VkRenderPassCreateInfo.pAttachments(createInfo, colorAttachment);
            VkRenderPassCreateInfo.subpassCount(createInfo, 1);
            VkRenderPassCreateInfo.pSubpasses(createInfo, subpass);
            VkRenderPassCreateInfo.dependencyCount(createInfo, 1);
            VkRenderPassCreateInfo.pDependencies(createInfo, dependency);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateRenderPass(device, createInfo, MemorySegment.NULL, out), "vkCreateRenderPass");
            renderPass = out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void createTrianglePipeline() {
        trianglePipelineLayout = createPipelineLayout(MemorySegment.NULL, 0);
        trianglePipeline = createGraphicsPipeline(
            "/shaders/triangle.vert.spv",
            "/shaders/triangle.frag.spv",
            trianglePipelineLayout,
            triangleBindingDescription(),
            triangleAttributeDescriptions(),
            false
        );
    }

    private void createTextPipeline() {
        textPipelineLayout = createPipelineLayout(descriptorSetLayout, 1);
        textPipeline = createGraphicsPipeline(
            "/shaders/text.vert.spv",
            "/shaders/text.frag.spv",
            textPipelineLayout,
            textBindingDescription(),
            textAttributeDescriptions(),
            true
        );
    }

    private MemorySegment createPipelineLayout(MemorySegment setLayout, int setLayoutCount) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment createInfo = VkPipelineLayoutCreateInfo.allocate(local);
            VkPipelineLayoutCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO());
            if (setLayoutCount > 0) {
                MemorySegment setLayouts = local.allocate(MemoryLayout.sequenceLayout(setLayoutCount, ValueLayout.ADDRESS));
                setLayouts.setAtIndex(ValueLayout.ADDRESS, 0, setLayout);
                VkPipelineLayoutCreateInfo.setLayoutCount(createInfo, setLayoutCount);
                VkPipelineLayoutCreateInfo.pSetLayouts(createInfo, setLayouts);
            } else {
                VkPipelineLayoutCreateInfo.setLayoutCount(createInfo, 0);
                VkPipelineLayoutCreateInfo.pSetLayouts(createInfo, MemorySegment.NULL);
            }
            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreatePipelineLayout(device, createInfo, MemorySegment.NULL, out), "vkCreatePipelineLayout");
            return out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private MemorySegment createGraphicsPipeline(
        String vertexShaderResource,
        String fragmentShaderResource,
        MemorySegment pipelineLayout,
        VertexLayoutDescription vertexLayout,
        MemorySegment attributeDescriptions,
        boolean enableBlending
    ) {
        byte[] vertexShader = readResource(vertexShaderResource);
        byte[] fragmentShader = readResource(fragmentShaderResource);

        MemorySegment vertexModule = createShaderModule(vertexShader);
        MemorySegment fragmentModule = createShaderModule(fragmentShader);

        try (Arena local = Arena.ofConfined()) {
            MemorySegment entryPoint = local.allocateFrom("main");

            MemorySegment shaderStages = VkPipelineShaderStageCreateInfo.allocateArray(2, local);
            MemorySegment vertexStage = VkPipelineShaderStageCreateInfo.asSlice(shaderStages, 0);
            VkPipelineShaderStageCreateInfo.sType(vertexStage, VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO());
            VkPipelineShaderStageCreateInfo.stage(vertexStage, VK_SHADER_STAGE_VERTEX_BIT());
            VkPipelineShaderStageCreateInfo.module(vertexStage, vertexModule);
            VkPipelineShaderStageCreateInfo.pName(vertexStage, entryPoint);

            MemorySegment fragmentStage = VkPipelineShaderStageCreateInfo.asSlice(shaderStages, 1);
            VkPipelineShaderStageCreateInfo.sType(fragmentStage, VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO());
            VkPipelineShaderStageCreateInfo.stage(fragmentStage, VK_SHADER_STAGE_FRAGMENT_BIT());
            VkPipelineShaderStageCreateInfo.module(fragmentStage, fragmentModule);
            VkPipelineShaderStageCreateInfo.pName(fragmentStage, entryPoint);

            MemorySegment vertexInput = VkPipelineVertexInputStateCreateInfo.allocate(local);
            VkPipelineVertexInputStateCreateInfo.sType(vertexInput, VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO());
            VkPipelineVertexInputStateCreateInfo.vertexBindingDescriptionCount(vertexInput, 1);
            VkPipelineVertexInputStateCreateInfo.pVertexBindingDescriptions(vertexInput, vertexLayout.bindingDescription());
            VkPipelineVertexInputStateCreateInfo.vertexAttributeDescriptionCount(vertexInput, vertexLayout.attributeCount());
            VkPipelineVertexInputStateCreateInfo.pVertexAttributeDescriptions(vertexInput, attributeDescriptions);

            MemorySegment inputAssembly = VkPipelineInputAssemblyStateCreateInfo.allocate(local);
            VkPipelineInputAssemblyStateCreateInfo.sType(inputAssembly, VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO());
            VkPipelineInputAssemblyStateCreateInfo.topology(inputAssembly, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST());
            VkPipelineInputAssemblyStateCreateInfo.primitiveRestartEnable(inputAssembly, VK_FALSE());

            MemorySegment viewport = VkViewport.allocate(local);
            VkViewport.x(viewport, 0.0f);
            VkViewport.y(viewport, 0.0f);
            VkViewport.width(viewport, (float) swapchainExtentWidth);
            VkViewport.height(viewport, (float) swapchainExtentHeight);
            VkViewport.minDepth(viewport, 0.0f);
            VkViewport.maxDepth(viewport, 1.0f);

            MemorySegment scissor = VkRect2D.allocate(local);
            VkOffset2D.x(VkRect2D.offset(scissor), 0);
            VkOffset2D.y(VkRect2D.offset(scissor), 0);
            VkExtent2D.width(VkRect2D.extent(scissor), swapchainExtentWidth);
            VkExtent2D.height(VkRect2D.extent(scissor), swapchainExtentHeight);

            MemorySegment viewportState = VkPipelineViewportStateCreateInfo.allocate(local);
            VkPipelineViewportStateCreateInfo.sType(viewportState, VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO());
            VkPipelineViewportStateCreateInfo.viewportCount(viewportState, 1);
            VkPipelineViewportStateCreateInfo.pViewports(viewportState, viewport);
            VkPipelineViewportStateCreateInfo.scissorCount(viewportState, 1);
            VkPipelineViewportStateCreateInfo.pScissors(viewportState, scissor);

            MemorySegment rasterizer = VkPipelineRasterizationStateCreateInfo.allocate(local);
            VkPipelineRasterizationStateCreateInfo.sType(rasterizer, VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO());
            VkPipelineRasterizationStateCreateInfo.depthClampEnable(rasterizer, VK_FALSE());
            VkPipelineRasterizationStateCreateInfo.rasterizerDiscardEnable(rasterizer, VK_FALSE());
            VkPipelineRasterizationStateCreateInfo.polygonMode(rasterizer, VK_POLYGON_MODE_FILL());
            VkPipelineRasterizationStateCreateInfo.lineWidth(rasterizer, 1.0f);
            VkPipelineRasterizationStateCreateInfo.cullMode(rasterizer, VK_CULL_MODE_NONE());
            VkPipelineRasterizationStateCreateInfo.frontFace(rasterizer, VK_FRONT_FACE_CLOCKWISE());
            VkPipelineRasterizationStateCreateInfo.depthBiasEnable(rasterizer, VK_FALSE());

            MemorySegment multisampling = VkPipelineMultisampleStateCreateInfo.allocate(local);
            VkPipelineMultisampleStateCreateInfo.sType(multisampling, VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO());
            VkPipelineMultisampleStateCreateInfo.rasterizationSamples(multisampling, VK_SAMPLE_COUNT_1_BIT());
            VkPipelineMultisampleStateCreateInfo.sampleShadingEnable(multisampling, VK_FALSE());

            MemorySegment colorBlendAttachment = VkPipelineColorBlendAttachmentState.allocate(local);
            VkPipelineColorBlendAttachmentState.colorWriteMask(colorBlendAttachment,
                VK_COLOR_COMPONENT_R_BIT() | VK_COLOR_COMPONENT_G_BIT() | VK_COLOR_COMPONENT_B_BIT() | VK_COLOR_COMPONENT_A_BIT());
            if (enableBlending) {
                VkPipelineColorBlendAttachmentState.blendEnable(colorBlendAttachment, VK_TRUE());
                VkPipelineColorBlendAttachmentState.srcColorBlendFactor(colorBlendAttachment, VK_BLEND_FACTOR_SRC_ALPHA());
                VkPipelineColorBlendAttachmentState.dstColorBlendFactor(colorBlendAttachment, VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA());
                VkPipelineColorBlendAttachmentState.colorBlendOp(colorBlendAttachment, VK_BLEND_OP_ADD());
                VkPipelineColorBlendAttachmentState.srcAlphaBlendFactor(colorBlendAttachment, VK_BLEND_FACTOR_ONE());
                VkPipelineColorBlendAttachmentState.dstAlphaBlendFactor(colorBlendAttachment, VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA());
                VkPipelineColorBlendAttachmentState.alphaBlendOp(colorBlendAttachment, VK_BLEND_OP_ADD());
            } else {
                VkPipelineColorBlendAttachmentState.blendEnable(colorBlendAttachment, VK_FALSE());
            }

            MemorySegment colorBlending = VkPipelineColorBlendStateCreateInfo.allocate(local);
            VkPipelineColorBlendStateCreateInfo.sType(colorBlending, VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO());
            VkPipelineColorBlendStateCreateInfo.logicOpEnable(colorBlending, VK_FALSE());
            VkPipelineColorBlendStateCreateInfo.logicOp(colorBlending, VK_LOGIC_OP_COPY());
            VkPipelineColorBlendStateCreateInfo.attachmentCount(colorBlending, 1);
            VkPipelineColorBlendStateCreateInfo.pAttachments(colorBlending, colorBlendAttachment);
            VkPipelineColorBlendStateCreateInfo.blendConstants(colorBlending, 0, 0.0f);
            VkPipelineColorBlendStateCreateInfo.blendConstants(colorBlending, 1, 0.0f);
            VkPipelineColorBlendStateCreateInfo.blendConstants(colorBlending, 2, 0.0f);
            VkPipelineColorBlendStateCreateInfo.blendConstants(colorBlending, 3, 0.0f);

            MemorySegment pipelineInfo = VkGraphicsPipelineCreateInfo.allocate(local);
            VkGraphicsPipelineCreateInfo.sType(pipelineInfo, VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO());
            VkGraphicsPipelineCreateInfo.stageCount(pipelineInfo, 2);
            VkGraphicsPipelineCreateInfo.pStages(pipelineInfo, shaderStages);
            VkGraphicsPipelineCreateInfo.pVertexInputState(pipelineInfo, vertexInput);
            VkGraphicsPipelineCreateInfo.pInputAssemblyState(pipelineInfo, inputAssembly);
            VkGraphicsPipelineCreateInfo.pViewportState(pipelineInfo, viewportState);
            VkGraphicsPipelineCreateInfo.pRasterizationState(pipelineInfo, rasterizer);
            VkGraphicsPipelineCreateInfo.pMultisampleState(pipelineInfo, multisampling);
            VkGraphicsPipelineCreateInfo.pDepthStencilState(pipelineInfo, MemorySegment.NULL);
            VkGraphicsPipelineCreateInfo.pColorBlendState(pipelineInfo, colorBlending);
            VkGraphicsPipelineCreateInfo.pDynamicState(pipelineInfo, MemorySegment.NULL);
            VkGraphicsPipelineCreateInfo.layout(pipelineInfo, pipelineLayout);
            VkGraphicsPipelineCreateInfo.renderPass(pipelineInfo, renderPass);
            VkGraphicsPipelineCreateInfo.subpass(pipelineInfo, 0);
            VkGraphicsPipelineCreateInfo.basePipelineHandle(pipelineInfo, MemorySegment.NULL);
            VkGraphicsPipelineCreateInfo.basePipelineIndex(pipelineInfo, -1);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateGraphicsPipelines(device, MemorySegment.NULL, 1, pipelineInfo, MemorySegment.NULL, out),
                "vkCreateGraphicsPipelines");
            return out.get(ValueLayout.ADDRESS, 0);
        } finally {
            vkDestroyShaderModule(device, fragmentModule, MemorySegment.NULL);
            vkDestroyShaderModule(device, vertexModule, MemorySegment.NULL);
        }
    }

    private void createFramebuffers() {
        framebuffers.clear();
        try (Arena local = Arena.ofConfined()) {
            for (MemorySegment imageView : swapchainImageViews) {
                MemorySegment attachments = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
                attachments.setAtIndex(ValueLayout.ADDRESS, 0, imageView);

                MemorySegment createInfo = VkFramebufferCreateInfo.allocate(local);
                VkFramebufferCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO());
                VkFramebufferCreateInfo.renderPass(createInfo, renderPass);
                VkFramebufferCreateInfo.attachmentCount(createInfo, 1);
                VkFramebufferCreateInfo.pAttachments(createInfo, attachments);
                VkFramebufferCreateInfo.width(createInfo, swapchainExtentWidth);
                VkFramebufferCreateInfo.height(createInfo, swapchainExtentHeight);
                VkFramebufferCreateInfo.layers(createInfo, 1);

                MemorySegment out = local.allocate(ValueLayout.ADDRESS);
                check(vkCreateFramebuffer(device, createInfo, MemorySegment.NULL, out), "vkCreateFramebuffer");
                framebuffers.add(out.get(ValueLayout.ADDRESS, 0));
            }
        }
    }

    private void createOrUpdateTextVertexBuffer() {
        destroyBuffer(textVertexBuffer, textVertexMemory);
        textVertexBuffer = MemorySegment.NULL;
        textVertexMemory = MemorySegment.NULL;

        float[] quadVertices = buildTextQuadVertices();
        long size = (long) quadVertices.length * Float.BYTES;
        BufferAllocation allocation = createBuffer(size,
            VK_BUFFER_USAGE_VERTEX_BUFFER_BIT(),
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT() | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT());
        textVertexBuffer = allocation.buffer();
        textVertexMemory = allocation.memory();
        writeFloatArray(textVertexMemory, quadVertices);
    }

    private void allocateCommandBuffers() {
        freeCommandBuffers();
        try (Arena local = Arena.ofConfined()) {
            MemorySegment allocInfo = VkCommandBufferAllocateInfo.allocate(local);
            VkCommandBufferAllocateInfo.sType(allocInfo, VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO());
            VkCommandBufferAllocateInfo.commandPool(allocInfo, commandPool);
            VkCommandBufferAllocateInfo.level(allocInfo, VK_COMMAND_BUFFER_LEVEL_PRIMARY());
            VkCommandBufferAllocateInfo.commandBufferCount(allocInfo, framebuffers.size());

            MemorySegment out = local.allocate(MemoryLayout.sequenceLayout(framebuffers.size(), ValueLayout.ADDRESS));
            check(vkAllocateCommandBuffers(device, allocInfo, out), "vkAllocateCommandBuffers");

            commandBuffers.clear();
            for (int i = 0; i < framebuffers.size(); i++) {
                commandBuffers.add(out.getAtIndex(ValueLayout.ADDRESS, i));
            }
        }
    }

    private void recordCommandBuffers() {
        for (int i = 0; i < commandBuffers.size(); i++) {
            MemorySegment commandBuffer = commandBuffers.get(i);
            try (Arena local = Arena.ofConfined()) {
                MemorySegment beginInfo = VkCommandBufferBeginInfo.allocate(local);
                VkCommandBufferBeginInfo.sType(beginInfo, VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO());
                check(vkBeginCommandBuffer(commandBuffer, beginInfo), "vkBeginCommandBuffer");

                MemorySegment clearValue = VkClearValue.allocate(local);
                VkClearColorValue.float32(VkClearValue.color(clearValue), 0, 0.05f);
                VkClearColorValue.float32(VkClearValue.color(clearValue), 1, 0.08f);
                VkClearColorValue.float32(VkClearValue.color(clearValue), 2, 0.14f);
                VkClearColorValue.float32(VkClearValue.color(clearValue), 3, 1.0f);

                MemorySegment renderPassInfo = VkRenderPassBeginInfo.allocate(local);
                VkRenderPassBeginInfo.sType(renderPassInfo, VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO());
                VkRenderPassBeginInfo.renderPass(renderPassInfo, renderPass);
                VkRenderPassBeginInfo.framebuffer(renderPassInfo, framebuffers.get(i));
                VkOffset2D.x(VkRect2D.offset(VkRenderPassBeginInfo.renderArea(renderPassInfo)), 0);
                VkOffset2D.y(VkRect2D.offset(VkRenderPassBeginInfo.renderArea(renderPassInfo)), 0);
                VkExtent2D.width(VkRect2D.extent(VkRenderPassBeginInfo.renderArea(renderPassInfo)), swapchainExtentWidth);
                VkExtent2D.height(VkRect2D.extent(VkRenderPassBeginInfo.renderArea(renderPassInfo)), swapchainExtentHeight);
                VkRenderPassBeginInfo.clearValueCount(renderPassInfo, 1);
                VkRenderPassBeginInfo.pClearValues(renderPassInfo, clearValue);

                vkCmdBeginRenderPass(commandBuffer, renderPassInfo, VK_SUBPASS_CONTENTS_INLINE());

                MemorySegment triangleVertexBuffers = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
                triangleVertexBuffers.setAtIndex(ValueLayout.ADDRESS, 0, triangleVertexBuffer);
                MemorySegment zeroOffsets = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.JAVA_LONG));
                zeroOffsets.setAtIndex(ValueLayout.JAVA_LONG, 0, 0L);

                vkCmdBindPipeline(commandBuffer, VK_PIPELINE_BIND_POINT_GRAPHICS(), trianglePipeline);
                vkCmdBindVertexBuffers(commandBuffer, 0, 1, triangleVertexBuffers, zeroOffsets);
                vkCmdDraw(commandBuffer, 3, 1, 0, 0);

                MemorySegment textVertexBuffers = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
                textVertexBuffers.setAtIndex(ValueLayout.ADDRESS, 0, textVertexBuffer);
                MemorySegment textOffsets = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.JAVA_LONG));
                textOffsets.setAtIndex(ValueLayout.JAVA_LONG, 0, 0L);
                MemorySegment descriptorSets = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
                descriptorSets.setAtIndex(ValueLayout.ADDRESS, 0, descriptorSet);

                vkCmdBindPipeline(commandBuffer, VK_PIPELINE_BIND_POINT_GRAPHICS(), textPipeline);
                vkCmdBindVertexBuffers(commandBuffer, 0, 1, textVertexBuffers, textOffsets);
                vkCmdBindDescriptorSets(commandBuffer, VK_PIPELINE_BIND_POINT_GRAPHICS(), textPipelineLayout,
                    0, 1, descriptorSets, 0, MemorySegment.NULL);
                vkCmdDraw(commandBuffer, 6, 1, 0, 0);

                vkCmdEndRenderPass(commandBuffer);
                check(vkEndCommandBuffer(commandBuffer), "vkEndCommandBuffer");
            }
        }
    }

    private void createSyncObjects() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment semaphoreInfo = VkSemaphoreCreateInfo.allocate(local);
            VkSemaphoreCreateInfo.sType(semaphoreInfo, VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO());

            MemorySegment fenceInfo = VkFenceCreateInfo.allocate(local);
            VkFenceCreateInfo.sType(fenceInfo, VK_STRUCTURE_TYPE_FENCE_CREATE_INFO());
            VkFenceCreateInfo.flags(fenceInfo, VK_FENCE_CREATE_SIGNALED_BIT());

            for (int i = 0; i < MAX_FRAMES_IN_FLIGHT; i++) {
                MemorySegment imageAvailableOut = local.allocate(ValueLayout.ADDRESS);
                MemorySegment renderFinishedOut = local.allocate(ValueLayout.ADDRESS);
                MemorySegment fenceOut = local.allocate(ValueLayout.ADDRESS);

                check(vkCreateSemaphore(device, semaphoreInfo, MemorySegment.NULL, imageAvailableOut), "vkCreateSemaphore(imageAvailable)");
                check(vkCreateSemaphore(device, semaphoreInfo, MemorySegment.NULL, renderFinishedOut), "vkCreateSemaphore(renderFinished)");
                check(vkCreateFence(device, fenceInfo, MemorySegment.NULL, fenceOut), "vkCreateFence");

                imageAvailableSemaphores[i] = imageAvailableOut.get(ValueLayout.ADDRESS, 0);
                renderFinishedSemaphores[i] = renderFinishedOut.get(ValueLayout.ADDRESS, 0);
                inFlightFences[i] = fenceOut.get(ValueLayout.ADDRESS, 0);
            }
        }
    }

    private void drawFrame() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment fenceArray = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
            fenceArray.setAtIndex(ValueLayout.ADDRESS, 0, inFlightFences[currentFrame]);
            check(vkWaitForFences(device, 1, fenceArray, VK_TRUE(), UINT64_MAX), "vkWaitForFences");

            MemorySegment imageIndex = local.allocate(ValueLayout.JAVA_INT);
            int acquireResult = vkAcquireNextImageKHR(device, swapchain, UINT64_MAX,
                imageAvailableSemaphores[currentFrame], MemorySegment.NULL, imageIndex);
            if (acquireResult == VK_ERROR_OUT_OF_DATE_KHR()) {
                recreateSwapchain();
                return;
            }
            if (acquireResult != VK_SUCCESS() && acquireResult != VK_SUBOPTIMAL_KHR()) {
                throw new VulkanException("vkAcquireNextImageKHR failed with code " + acquireResult);
            }

            check(vkResetFences(device, 1, fenceArray), "vkResetFences");

            int swapchainImageIndex = imageIndex.get(ValueLayout.JAVA_INT, 0);
            MemorySegment waitSemaphores = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
            waitSemaphores.setAtIndex(ValueLayout.ADDRESS, 0, imageAvailableSemaphores[currentFrame]);
            MemorySegment waitStages = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.JAVA_INT));
            waitStages.setAtIndex(ValueLayout.JAVA_INT, 0, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT());
            MemorySegment commandBufferArray = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
            commandBufferArray.setAtIndex(ValueLayout.ADDRESS, 0, commandBuffers.get(swapchainImageIndex));
            MemorySegment signalSemaphores = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
            signalSemaphores.setAtIndex(ValueLayout.ADDRESS, 0, renderFinishedSemaphores[currentFrame]);

            MemorySegment submitInfo = VkSubmitInfo.allocate(local);
            VkSubmitInfo.sType(submitInfo, VK_STRUCTURE_TYPE_SUBMIT_INFO());
            VkSubmitInfo.waitSemaphoreCount(submitInfo, 1);
            VkSubmitInfo.pWaitSemaphores(submitInfo, waitSemaphores);
            VkSubmitInfo.pWaitDstStageMask(submitInfo, waitStages);
            VkSubmitInfo.commandBufferCount(submitInfo, 1);
            VkSubmitInfo.pCommandBuffers(submitInfo, commandBufferArray);
            VkSubmitInfo.signalSemaphoreCount(submitInfo, 1);
            VkSubmitInfo.pSignalSemaphores(submitInfo, signalSemaphores);

            check(vkQueueSubmit(graphicsQueue, 1, submitInfo, inFlightFences[currentFrame]), "vkQueueSubmit");

            MemorySegment swapchains = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
            swapchains.setAtIndex(ValueLayout.ADDRESS, 0, swapchain);
            MemorySegment imageIndices = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.JAVA_INT));
            imageIndices.setAtIndex(ValueLayout.JAVA_INT, 0, swapchainImageIndex);

            MemorySegment presentInfo = VkPresentInfoKHR.allocate(local);
            VkPresentInfoKHR.sType(presentInfo, VK_STRUCTURE_TYPE_PRESENT_INFO_KHR());
            VkPresentInfoKHR.waitSemaphoreCount(presentInfo, 1);
            VkPresentInfoKHR.pWaitSemaphores(presentInfo, signalSemaphores);
            VkPresentInfoKHR.swapchainCount(presentInfo, 1);
            VkPresentInfoKHR.pSwapchains(presentInfo, swapchains);
            VkPresentInfoKHR.pImageIndices(presentInfo, imageIndices);
            VkPresentInfoKHR.pResults(presentInfo, MemorySegment.NULL);

            int presentResult = vkQueuePresentKHR(presentQueue, presentInfo);
            if (presentResult == VK_ERROR_OUT_OF_DATE_KHR() || presentResult == VK_SUBOPTIMAL_KHR()) {
                recreateSwapchain();
            } else if (presentResult != VK_SUCCESS()) {
                throw new VulkanException("vkQueuePresentKHR failed with code " + presentResult);
            }

            currentFrame = (currentFrame + 1) % MAX_FRAMES_IN_FLIGHT;
        }
    }

    private BufferAllocation createBuffer(long size, int usage, int properties) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment createInfo = VkBufferCreateInfo.allocate(local);
            VkBufferCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO());
            VkBufferCreateInfo.size(createInfo, size);
            VkBufferCreateInfo.usage(createInfo, usage);
            VkBufferCreateInfo.sharingMode(createInfo, VK_SHARING_MODE_EXCLUSIVE());

            MemorySegment bufferOut = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateBuffer(device, createInfo, MemorySegment.NULL, bufferOut), "vkCreateBuffer");
            MemorySegment buffer = bufferOut.get(ValueLayout.ADDRESS, 0);

            MemorySegment requirements = VkMemoryRequirements.allocate(local);
            vkGetBufferMemoryRequirements(device, buffer, requirements);

            MemorySegment allocInfo = VkMemoryAllocateInfo.allocate(local);
            VkMemoryAllocateInfo.sType(allocInfo, VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO());
            VkMemoryAllocateInfo.allocationSize(allocInfo, VkMemoryRequirements.size(requirements));
            VkMemoryAllocateInfo.memoryTypeIndex(allocInfo, findMemoryType(VkMemoryRequirements.memoryTypeBits(requirements), properties));

            MemorySegment memoryOut = local.allocate(ValueLayout.ADDRESS);
            check(vkAllocateMemory(device, allocInfo, MemorySegment.NULL, memoryOut), "vkAllocateMemory(buffer)");
            MemorySegment memory = memoryOut.get(ValueLayout.ADDRESS, 0);

            check(vkBindBufferMemory(device, buffer, memory, 0), "vkBindBufferMemory");
            return new BufferAllocation(buffer, memory, size);
        }
    }

    private ImageAllocation createImage(int width, int height, int format, int tiling, int usage, int properties) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment createInfo = VkImageCreateInfo.allocate(local);
            VkImageCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO());
            VkImageCreateInfo.imageType(createInfo, VK_IMAGE_TYPE_2D());
            VkExtent3D.width(VkImageCreateInfo.extent(createInfo), width);
            VkExtent3D.height(VkImageCreateInfo.extent(createInfo), height);
            VkExtent3D.depth(VkImageCreateInfo.extent(createInfo), 1);
            VkImageCreateInfo.mipLevels(createInfo, 1);
            VkImageCreateInfo.arrayLayers(createInfo, 1);
            VkImageCreateInfo.format(createInfo, format);
            VkImageCreateInfo.tiling(createInfo, tiling);
            VkImageCreateInfo.initialLayout(createInfo, VK_IMAGE_LAYOUT_UNDEFINED());
            VkImageCreateInfo.usage(createInfo, usage);
            VkImageCreateInfo.sharingMode(createInfo, VK_SHARING_MODE_EXCLUSIVE());
            VkImageCreateInfo.samples(createInfo, VK_SAMPLE_COUNT_1_BIT());
            VkImageCreateInfo.flags(createInfo, 0);

            MemorySegment imageOut = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateImage(device, createInfo, MemorySegment.NULL, imageOut), "vkCreateImage");
            MemorySegment image = imageOut.get(ValueLayout.ADDRESS, 0);

            MemorySegment requirements = VkMemoryRequirements.allocate(local);
            vkGetImageMemoryRequirements(device, image, requirements);

            MemorySegment allocInfo = VkMemoryAllocateInfo.allocate(local);
            VkMemoryAllocateInfo.sType(allocInfo, VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO());
            VkMemoryAllocateInfo.allocationSize(allocInfo, VkMemoryRequirements.size(requirements));
            VkMemoryAllocateInfo.memoryTypeIndex(allocInfo, findMemoryType(VkMemoryRequirements.memoryTypeBits(requirements), properties));

            MemorySegment memoryOut = local.allocate(ValueLayout.ADDRESS);
            check(vkAllocateMemory(device, allocInfo, MemorySegment.NULL, memoryOut), "vkAllocateMemory(image)");
            MemorySegment memory = memoryOut.get(ValueLayout.ADDRESS, 0);

            check(vkBindImageMemory(device, image, memory, 0), "vkBindImageMemory");
            return new ImageAllocation(image, memory);
        }
    }

    private MemorySegment createImageView(MemorySegment image, int format) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment createInfo = VkImageViewCreateInfo.allocate(local);
            VkImageViewCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO());
            VkImageViewCreateInfo.image(createInfo, image);
            VkImageViewCreateInfo.viewType(createInfo, VK_IMAGE_VIEW_TYPE_2D());
            VkImageViewCreateInfo.format(createInfo, format);
            VkComponentMapping.r(VkImageViewCreateInfo.components(createInfo), VK_COMPONENT_SWIZZLE_IDENTITY());
            VkComponentMapping.g(VkImageViewCreateInfo.components(createInfo), VK_COMPONENT_SWIZZLE_IDENTITY());
            VkComponentMapping.b(VkImageViewCreateInfo.components(createInfo), VK_COMPONENT_SWIZZLE_IDENTITY());
            VkComponentMapping.a(VkImageViewCreateInfo.components(createInfo), VK_COMPONENT_SWIZZLE_IDENTITY());
            VkImageSubresourceRange.aspectMask(VkImageViewCreateInfo.subresourceRange(createInfo), VK_IMAGE_ASPECT_COLOR_BIT());
            VkImageSubresourceRange.baseMipLevel(VkImageViewCreateInfo.subresourceRange(createInfo), 0);
            VkImageSubresourceRange.levelCount(VkImageViewCreateInfo.subresourceRange(createInfo), 1);
            VkImageSubresourceRange.baseArrayLayer(VkImageViewCreateInfo.subresourceRange(createInfo), 0);
            VkImageSubresourceRange.layerCount(VkImageViewCreateInfo.subresourceRange(createInfo), 1);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateImageView(device, createInfo, MemorySegment.NULL, out), "vkCreateImageView");
            return out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void transitionImageLayout(MemorySegment image, int format, int oldLayout, int newLayout) {
        MemorySegment commandBuffer = beginSingleTimeCommands();
        try (Arena local = Arena.ofConfined()) {
            MemorySegment barrier = VkImageMemoryBarrier.allocate(local);
            VkImageMemoryBarrier.sType(barrier, VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER());
            VkImageMemoryBarrier.oldLayout(barrier, oldLayout);
            VkImageMemoryBarrier.newLayout(barrier, newLayout);
            VkImageMemoryBarrier.srcQueueFamilyIndex(barrier, VK_QUEUE_FAMILY_IGNORED());
            VkImageMemoryBarrier.dstQueueFamilyIndex(barrier, VK_QUEUE_FAMILY_IGNORED());
            VkImageMemoryBarrier.image(barrier, image);
            VkImageSubresourceRange.aspectMask(VkImageMemoryBarrier.subresourceRange(barrier), VK_IMAGE_ASPECT_COLOR_BIT());
            VkImageSubresourceRange.baseMipLevel(VkImageMemoryBarrier.subresourceRange(barrier), 0);
            VkImageSubresourceRange.levelCount(VkImageMemoryBarrier.subresourceRange(barrier), 1);
            VkImageSubresourceRange.baseArrayLayer(VkImageMemoryBarrier.subresourceRange(barrier), 0);
            VkImageSubresourceRange.layerCount(VkImageMemoryBarrier.subresourceRange(barrier), 1);

            int srcStage;
            int dstStage;
            if (oldLayout == VK_IMAGE_LAYOUT_UNDEFINED() && newLayout == VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL()) {
                VkImageMemoryBarrier.srcAccessMask(barrier, 0);
                VkImageMemoryBarrier.dstAccessMask(barrier, VK_ACCESS_TRANSFER_WRITE_BIT());
                srcStage = VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT();
                dstStage = VK_PIPELINE_STAGE_TRANSFER_BIT();
            } else if (oldLayout == VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL()
                && newLayout == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL()) {
                VkImageMemoryBarrier.srcAccessMask(barrier, VK_ACCESS_TRANSFER_WRITE_BIT());
                VkImageMemoryBarrier.dstAccessMask(barrier, VK_ACCESS_SHADER_READ_BIT());
                srcStage = VK_PIPELINE_STAGE_TRANSFER_BIT();
                dstStage = VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT();
            } else {
                throw new VulkanException("Unsupported image layout transition: " + oldLayout + " -> " + newLayout);
            }

            vkCmdPipelineBarrier(commandBuffer,
                srcStage,
                dstStage,
                0,
                0, MemorySegment.NULL,
                0, MemorySegment.NULL,
                1, barrier);
        }
        endSingleTimeCommands(commandBuffer);
    }

    private void copyBufferToImage(MemorySegment buffer, MemorySegment image, int width, int height) {
        MemorySegment commandBuffer = beginSingleTimeCommands();
        try (Arena local = Arena.ofConfined()) {
            MemorySegment region = VkBufferImageCopy.allocate(local);
            VkBufferImageCopy.bufferOffset(region, 0);
            VkBufferImageCopy.bufferRowLength(region, 0);
            VkBufferImageCopy.bufferImageHeight(region, 0);
            VkImageSubresourceLayers.aspectMask(VkBufferImageCopy.imageSubresource(region), VK_IMAGE_ASPECT_COLOR_BIT());
            VkImageSubresourceLayers.mipLevel(VkBufferImageCopy.imageSubresource(region), 0);
            VkImageSubresourceLayers.baseArrayLayer(VkBufferImageCopy.imageSubresource(region), 0);
            VkImageSubresourceLayers.layerCount(VkBufferImageCopy.imageSubresource(region), 1);
            VkOffset3D.x(VkBufferImageCopy.imageOffset(region), 0);
            VkOffset3D.y(VkBufferImageCopy.imageOffset(region), 0);
            VkOffset3D.z(VkBufferImageCopy.imageOffset(region), 0);
            VkExtent3D.width(VkBufferImageCopy.imageExtent(region), width);
            VkExtent3D.height(VkBufferImageCopy.imageExtent(region), height);
            VkExtent3D.depth(VkBufferImageCopy.imageExtent(region), 1);

            vkCmdCopyBufferToImage(commandBuffer, buffer, image,
                VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL(), 1, region);
        }
        endSingleTimeCommands(commandBuffer);
    }

    private MemorySegment beginSingleTimeCommands() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment allocInfo = VkCommandBufferAllocateInfo.allocate(local);
            VkCommandBufferAllocateInfo.sType(allocInfo, VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO());
            VkCommandBufferAllocateInfo.level(allocInfo, VK_COMMAND_BUFFER_LEVEL_PRIMARY());
            VkCommandBufferAllocateInfo.commandPool(allocInfo, commandPool);
            VkCommandBufferAllocateInfo.commandBufferCount(allocInfo, 1);

            MemorySegment commandBufferOut = local.allocate(ValueLayout.ADDRESS);
            check(vkAllocateCommandBuffers(device, allocInfo, commandBufferOut), "vkAllocateCommandBuffers(singleTime)");
            MemorySegment commandBuffer = commandBufferOut.get(ValueLayout.ADDRESS, 0);

            MemorySegment beginInfo = VkCommandBufferBeginInfo.allocate(local);
            VkCommandBufferBeginInfo.sType(beginInfo, VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO());
            VkCommandBufferBeginInfo.flags(beginInfo, VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT());
            check(vkBeginCommandBuffer(commandBuffer, beginInfo), "vkBeginCommandBuffer(singleTime)");
            return commandBuffer;
        }
    }

    private void endSingleTimeCommands(MemorySegment commandBuffer) {
        try (Arena local = Arena.ofConfined()) {
            check(vkEndCommandBuffer(commandBuffer), "vkEndCommandBuffer(singleTime)");

            MemorySegment commandBufferArray = local.allocate(MemoryLayout.sequenceLayout(1, ValueLayout.ADDRESS));
            commandBufferArray.setAtIndex(ValueLayout.ADDRESS, 0, commandBuffer);

            MemorySegment submitInfo = VkSubmitInfo.allocate(local);
            VkSubmitInfo.sType(submitInfo, VK_STRUCTURE_TYPE_SUBMIT_INFO());
            VkSubmitInfo.commandBufferCount(submitInfo, 1);
            VkSubmitInfo.pCommandBuffers(submitInfo, commandBufferArray);

            check(vkQueueSubmit(graphicsQueue, 1, submitInfo, MemorySegment.NULL), "vkQueueSubmit(singleTime)");
            check(vkQueueWaitIdle(graphicsQueue), "vkQueueWaitIdle(singleTime)");
            vkFreeCommandBuffers(device, commandPool, 1, commandBufferArray);
        }
    }

    private int findMemoryType(int typeFilter, int properties) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment memoryProperties = VkPhysicalDeviceMemoryProperties.allocate(local);
            vkGetPhysicalDeviceMemoryProperties(physicalDevice, memoryProperties);

            int memoryTypeCount = VkPhysicalDeviceMemoryProperties.memoryTypeCount(memoryProperties);
            for (int i = 0; i < memoryTypeCount; i++) {
                MemorySegment memoryType = VkPhysicalDeviceMemoryProperties.memoryTypes(memoryProperties, i);
                boolean typeSupported = ((typeFilter >> i) & 1) == 1;
                boolean flagsMatch = (VkMemoryType.propertyFlags(memoryType) & properties) == properties;
                if (typeSupported && flagsMatch) {
                    return i;
                }
            }
        }

        throw new VulkanException("Failed to find suitable memory type.");
    }

    private void writeFloatArray(MemorySegment deviceMemory, float[] values) {
        long size = (long) values.length * Float.BYTES;
        try (Arena local = Arena.ofConfined()) {
            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkMapMemory(device, deviceMemory, 0, size, 0, out), "vkMapMemory(floatArray)");
            MemorySegment mapped = out.get(ValueLayout.ADDRESS, 0).reinterpret(size);
            mapped.asByteBuffer()
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(values);
            vkUnmapMemory(device, deviceMemory);
        }
    }

    private void writeBytes(MemorySegment deviceMemory, byte[] bytes, long size) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkMapMemory(device, deviceMemory, 0, size, 0, out), "vkMapMemory(bytes)");
            MemorySegment mapped = out.get(ValueLayout.ADDRESS, 0).reinterpret(size);
            mapped.copyFrom(MemorySegment.ofArray(bytes));
            vkUnmapMemory(device, deviceMemory);
        }
    }

    private MemorySegment createShaderModule(byte[] code) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment codeSegment = local.allocate(code.length, 4);
            codeSegment.copyFrom(MemorySegment.ofArray(code));

            MemorySegment createInfo = VkShaderModuleCreateInfo.allocate(local);
            VkShaderModuleCreateInfo.sType(createInfo, VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO());
            VkShaderModuleCreateInfo.codeSize(createInfo, code.length);
            VkShaderModuleCreateInfo.pCode(createInfo, codeSegment);

            MemorySegment out = local.allocate(ValueLayout.ADDRESS);
            check(vkCreateShaderModule(device, createInfo, MemorySegment.NULL, out), "vkCreateShaderModule");
            return out.get(ValueLayout.ADDRESS, 0);
        }
    }

    private QueueFamilyIndices findQueueFamilies(MemorySegment candidate) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment count = local.allocate(ValueLayout.JAVA_INT);
            vkGetPhysicalDeviceQueueFamilyProperties(candidate, count, MemorySegment.NULL);
            int queueFamilyCount = count.get(ValueLayout.JAVA_INT, 0);
            MemorySegment queueFamilies = VkQueueFamilyProperties.allocateArray(queueFamilyCount, local);
            vkGetPhysicalDeviceQueueFamilyProperties(candidate, count, queueFamilies);

            int graphicsIndex = -1;
            int presentIndex = -1;
            for (int i = 0; i < queueFamilyCount; i++) {
                MemorySegment queueFamily = VkQueueFamilyProperties.asSlice(queueFamilies, i);
                if ((VkQueueFamilyProperties.queueFlags(queueFamily) & VK_QUEUE_GRAPHICS_BIT()) != 0) {
                    graphicsIndex = i;
                }

                MemorySegment presentSupport = local.allocate(ValueLayout.JAVA_INT);
                check(vkGetPhysicalDeviceSurfaceSupportKHR(candidate, i, surface, presentSupport),
                    "vkGetPhysicalDeviceSurfaceSupportKHR");
                if (presentSupport.get(ValueLayout.JAVA_INT, 0) == VK_TRUE()) {
                    presentIndex = i;
                }

                if (graphicsIndex >= 0 && presentIndex >= 0) {
                    break;
                }
            }

            return new QueueFamilyIndices(graphicsIndex, presentIndex);
        }
    }

    private boolean checkDeviceExtensionSupport(MemorySegment candidate) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment count = local.allocate(ValueLayout.JAVA_INT);
            check(vkEnumerateDeviceExtensionProperties(candidate, MemorySegment.NULL, count, MemorySegment.NULL),
                "vkEnumerateDeviceExtensionProperties(count)");
            int extensionCount = count.get(ValueLayout.JAVA_INT, 0);
            MemorySegment available = VkExtensionProperties.allocateArray(extensionCount, local);
            check(vkEnumerateDeviceExtensionProperties(candidate, MemorySegment.NULL, count, available),
                "vkEnumerateDeviceExtensionProperties(values)");

            Set<String> required = new LinkedHashSet<>(requiredDeviceExtensions());
            for (int i = 0; i < extensionCount; i++) {
                MemorySegment extension = VkExtensionProperties.asSlice(available, i);
                required.remove(VkExtensionProperties.extensionName(extension).getString(0));
            }
            return required.isEmpty();
        }
    }

    private List<String> requiredDeviceExtensions() {
        List<String> extensions = new ArrayList<>();
        extensions.add(VK_KHR_SWAPCHAIN_EXTENSION_NAME().getString(0));
        extensions.add("VK_KHR_portability_subset");
        return extensions;
    }

    private SwapchainSupportDetails querySwapchainSupport(MemorySegment candidate, Arena local) {
        MemorySegment capabilities = VkSurfaceCapabilitiesKHR.allocate(local);
        check(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(candidate, surface, capabilities),
            "vkGetPhysicalDeviceSurfaceCapabilitiesKHR");

        MemorySegment formatCount = local.allocate(ValueLayout.JAVA_INT);
        check(vkGetPhysicalDeviceSurfaceFormatsKHR(candidate, surface, formatCount, MemorySegment.NULL),
            "vkGetPhysicalDeviceSurfaceFormatsKHR(count)");
        int availableFormats = formatCount.get(ValueLayout.JAVA_INT, 0);
        MemorySegment formats = availableFormats == 0
            ? MemorySegment.NULL
            : VkSurfaceFormatKHR.allocateArray(availableFormats, local);
        if (availableFormats > 0) {
            check(vkGetPhysicalDeviceSurfaceFormatsKHR(candidate, surface, formatCount, formats),
                "vkGetPhysicalDeviceSurfaceFormatsKHR(values)");
        }

        MemorySegment presentModeCount = local.allocate(ValueLayout.JAVA_INT);
        check(vkGetPhysicalDeviceSurfacePresentModesKHR(candidate, surface, presentModeCount, MemorySegment.NULL),
            "vkGetPhysicalDeviceSurfacePresentModesKHR(count)");
        int availablePresentModes = presentModeCount.get(ValueLayout.JAVA_INT, 0);
        MemorySegment presentModes = availablePresentModes == 0
            ? MemorySegment.NULL
            : local.allocate(MemoryLayout.sequenceLayout(availablePresentModes, ValueLayout.JAVA_INT));
        if (availablePresentModes > 0) {
            check(vkGetPhysicalDeviceSurfacePresentModesKHR(candidate, surface, presentModeCount, presentModes),
                "vkGetPhysicalDeviceSurfacePresentModesKHR(values)");
        }

        return new SwapchainSupportDetails(capabilities, formats, availableFormats, presentModes, availablePresentModes);
    }

    private SurfaceFormatChoice chooseSurfaceFormat(SwapchainSupportDetails support) {
        for (int i = 0; i < support.formatCount(); i++) {
            MemorySegment format = VkSurfaceFormatKHR.asSlice(support.formats(), i);
            if (VkSurfaceFormatKHR.format(format) == VK_FORMAT_B8G8R8A8_SRGB()
                && VkSurfaceFormatKHR.colorSpace(format) == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR()) {
                return new SurfaceFormatChoice(
                    VkSurfaceFormatKHR.format(format),
                    VkSurfaceFormatKHR.colorSpace(format));
            }
        }

        MemorySegment fallback = VkSurfaceFormatKHR.asSlice(support.formats(), 0);
        return new SurfaceFormatChoice(
            VkSurfaceFormatKHR.format(fallback),
            VkSurfaceFormatKHR.colorSpace(fallback));
    }

    private int choosePresentMode(SwapchainSupportDetails support) {
        for (int i = 0; i < support.presentModeCount(); i++) {
            int presentMode = support.presentModes().getAtIndex(ValueLayout.JAVA_INT, i);
            if (presentMode == VK_PRESENT_MODE_MAILBOX_KHR()) {
                return presentMode;
            }
        }
        return VK_PRESENT_MODE_FIFO_KHR();
    }

    private ExtentChoice chooseExtent(SwapchainSupportDetails support, Arena local) {
        MemorySegment currentExtent = VkSurfaceCapabilitiesKHR.currentExtent(support.capabilities());
        int currentWidth = VkExtent2D.width(currentExtent);
        if (Integer.toUnsignedLong(currentWidth) != 0xFFFFFFFFL) {
            MemorySegment extent = VkExtent2D.allocate(local);
            VkExtent2D.width(extent, currentWidth);
            VkExtent2D.height(extent, VkExtent2D.height(currentExtent));
            return new ExtentChoice(extent);
        }

        Glfw.FramebufferSize size = Glfw.getFramebufferSize(window, local);
        int clampedWidth = clamp(size.width(),
            VkExtent2D.width(VkSurfaceCapabilitiesKHR.minImageExtent(support.capabilities())),
            VkExtent2D.width(VkSurfaceCapabilitiesKHR.maxImageExtent(support.capabilities())));
        int clampedHeight = clamp(size.height(),
            VkExtent2D.height(VkSurfaceCapabilitiesKHR.minImageExtent(support.capabilities())),
            VkExtent2D.height(VkSurfaceCapabilitiesKHR.maxImageExtent(support.capabilities())));

        MemorySegment extent = VkExtent2D.allocate(local);
        VkExtent2D.width(extent, clampedWidth);
        VkExtent2D.height(extent, clampedHeight);
        return new ExtentChoice(extent);
    }

    private VertexLayoutDescription triangleBindingDescription() {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment binding = VkVertexInputBindingDescription.allocate(arena);
            VkVertexInputBindingDescription.binding(binding, 0);
            VkVertexInputBindingDescription.stride(binding, 5 * Float.BYTES);
            VkVertexInputBindingDescription.inputRate(binding, VK_VERTEX_INPUT_RATE_VERTEX());
            return new VertexLayoutDescription(binding, 2);
        }
    }

    private MemorySegment triangleAttributeDescriptions() {
        MemorySegment attributes = VkVertexInputAttributeDescription.allocateArray(2, arena);
        MemorySegment position = VkVertexInputAttributeDescription.asSlice(attributes, 0);
        VkVertexInputAttributeDescription.binding(position, 0);
        VkVertexInputAttributeDescription.location(position, 0);
        VkVertexInputAttributeDescription.format(position, VK_FORMAT_R32G32_SFLOAT());
        VkVertexInputAttributeDescription.offset(position, 0);

        MemorySegment color = VkVertexInputAttributeDescription.asSlice(attributes, 1);
        VkVertexInputAttributeDescription.binding(color, 0);
        VkVertexInputAttributeDescription.location(color, 1);
        VkVertexInputAttributeDescription.format(color, VK_FORMAT_R32G32B32_SFLOAT());
        VkVertexInputAttributeDescription.offset(color, 2 * Float.BYTES);
        return attributes;
    }

    private VertexLayoutDescription textBindingDescription() {
        MemorySegment binding = VkVertexInputBindingDescription.allocate(arena);
        VkVertexInputBindingDescription.binding(binding, 0);
        VkVertexInputBindingDescription.stride(binding, 4 * Float.BYTES);
        VkVertexInputBindingDescription.inputRate(binding, VK_VERTEX_INPUT_RATE_VERTEX());
        return new VertexLayoutDescription(binding, 2);
    }

    private MemorySegment textAttributeDescriptions() {
        MemorySegment attributes = VkVertexInputAttributeDescription.allocateArray(2, arena);
        MemorySegment position = VkVertexInputAttributeDescription.asSlice(attributes, 0);
        VkVertexInputAttributeDescription.binding(position, 0);
        VkVertexInputAttributeDescription.location(position, 0);
        VkVertexInputAttributeDescription.format(position, VK_FORMAT_R32G32_SFLOAT());
        VkVertexInputAttributeDescription.offset(position, 0);

        MemorySegment texCoord = VkVertexInputAttributeDescription.asSlice(attributes, 1);
        VkVertexInputAttributeDescription.binding(texCoord, 0);
        VkVertexInputAttributeDescription.location(texCoord, 1);
        VkVertexInputAttributeDescription.format(texCoord, VK_FORMAT_R32G32_SFLOAT());
        VkVertexInputAttributeDescription.offset(texCoord, 2 * Float.BYTES);
        return attributes;
    }

    private float[] buildTextQuadVertices() {
        float rawWidth = (2.0f * textBitmap.width()) / swapchainExtentWidth;
        float rawHeight = (2.0f * textBitmap.height()) / swapchainExtentHeight;

        float scale = Math.min(0.82f / rawWidth, 0.34f / rawHeight);
        float width = rawWidth * scale;
        float height = rawHeight * scale;

        float left = 0.10f;
        float top = 0.30f;
        float right = left + width;
        float bottom = top - height;

        return new float[] {
            left,  top,    0.0f, 0.0f,
            right, top,    1.0f, 0.0f,
            right, bottom, 1.0f, 1.0f,

            left,  top,    0.0f, 0.0f,
            right, bottom, 1.0f, 1.0f,
            left,  bottom, 0.0f, 1.0f
        };
    }

    private byte[] readResource(String resourcePath) {
        try (InputStream stream = VulkanTriangleApp.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new VulkanException("Missing resource: " + resourcePath);
            }
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new VulkanException("Failed to read resource: " + resourcePath, e);
        }
    }

    private MemorySegment allocateCStringArray(List<String> values, Arena local) {
        MemorySegment array = local.allocate(MemoryLayout.sequenceLayout(values.size(), ValueLayout.ADDRESS));
        for (int i = 0; i < values.size(); i++) {
            array.setAtIndex(ValueLayout.ADDRESS, i, local.allocateFrom(values.get(i)));
        }
        return array;
    }

    private void freeCommandBuffers() {
        if (commandBuffers.isEmpty() || isNull(device) || isNull(commandPool)) {
            commandBuffers.clear();
            return;
        }
        try (Arena local = Arena.ofConfined()) {
            MemorySegment commandBufferArray = local.allocate(MemoryLayout.sequenceLayout(commandBuffers.size(), ValueLayout.ADDRESS));
            for (int i = 0; i < commandBuffers.size(); i++) {
                commandBufferArray.setAtIndex(ValueLayout.ADDRESS, i, commandBuffers.get(i));
            }
            vkFreeCommandBuffers(device, commandPool, commandBuffers.size(), commandBufferArray);
            commandBuffers.clear();
        }
    }

    private void cleanupSwapchain() {
        freeCommandBuffers();

        destroyBuffer(textVertexBuffer, textVertexMemory);
        textVertexBuffer = MemorySegment.NULL;
        textVertexMemory = MemorySegment.NULL;

        for (MemorySegment framebuffer : framebuffers) {
            if (!isNull(framebuffer)) {
                vkDestroyFramebuffer(device, framebuffer, MemorySegment.NULL);
            }
        }
        framebuffers.clear();

        if (!isNull(textPipeline)) {
            vkDestroyPipeline(device, textPipeline, MemorySegment.NULL);
            textPipeline = MemorySegment.NULL;
        }
        if (!isNull(textPipelineLayout)) {
            vkDestroyPipelineLayout(device, textPipelineLayout, MemorySegment.NULL);
            textPipelineLayout = MemorySegment.NULL;
        }
        if (!isNull(trianglePipeline)) {
            vkDestroyPipeline(device, trianglePipeline, MemorySegment.NULL);
            trianglePipeline = MemorySegment.NULL;
        }
        if (!isNull(trianglePipelineLayout)) {
            vkDestroyPipelineLayout(device, trianglePipelineLayout, MemorySegment.NULL);
            trianglePipelineLayout = MemorySegment.NULL;
        }
        if (!isNull(renderPass)) {
            vkDestroyRenderPass(device, renderPass, MemorySegment.NULL);
            renderPass = MemorySegment.NULL;
        }

        for (MemorySegment imageView : swapchainImageViews) {
            if (!isNull(imageView)) {
                vkDestroyImageView(device, imageView, MemorySegment.NULL);
            }
        }
        swapchainImageViews.clear();
        swapchainImages.clear();

        if (!isNull(swapchain)) {
            vkDestroySwapchainKHR(device, swapchain, MemorySegment.NULL);
            swapchain = MemorySegment.NULL;
        }
    }

    private void cleanup() {
        if (!isNull(device)) {
            vkDeviceWaitIdle(device);
        }

        cleanupSwapchain();

        if (!isNull(descriptorPool)) {
            vkDestroyDescriptorPool(device, descriptorPool, MemorySegment.NULL);
            descriptorPool = MemorySegment.NULL;
        }
        if (!isNull(descriptorSetLayout)) {
            vkDestroyDescriptorSetLayout(device, descriptorSetLayout, MemorySegment.NULL);
            descriptorSetLayout = MemorySegment.NULL;
        }

        if (!isNull(textSampler)) {
            vkDestroySampler(device, textSampler, MemorySegment.NULL);
            textSampler = MemorySegment.NULL;
        }
        if (!isNull(textImageView)) {
            vkDestroyImageView(device, textImageView, MemorySegment.NULL);
            textImageView = MemorySegment.NULL;
        }
        if (!isNull(textImage)) {
            vkDestroyImage(device, textImage, MemorySegment.NULL);
            textImage = MemorySegment.NULL;
        }
        if (!isNull(textImageMemory)) {
            vkFreeMemory(device, textImageMemory, MemorySegment.NULL);
            textImageMemory = MemorySegment.NULL;
        }

        destroyBuffer(triangleVertexBuffer, triangleVertexMemory);
        triangleVertexBuffer = MemorySegment.NULL;
        triangleVertexMemory = MemorySegment.NULL;

        for (int i = 0; i < MAX_FRAMES_IN_FLIGHT; i++) {
            if (!isNull(renderFinishedSemaphores[i])) {
                vkDestroySemaphore(device, renderFinishedSemaphores[i], MemorySegment.NULL);
            }
            if (!isNull(imageAvailableSemaphores[i])) {
                vkDestroySemaphore(device, imageAvailableSemaphores[i], MemorySegment.NULL);
            }
            if (!isNull(inFlightFences[i])) {
                vkDestroyFence(device, inFlightFences[i], MemorySegment.NULL);
            }
        }

        if (!isNull(commandPool)) {
            vkDestroyCommandPool(device, commandPool, MemorySegment.NULL);
            commandPool = MemorySegment.NULL;
        }

        if (!isNull(device)) {
            vkDestroyDevice(device, MemorySegment.NULL);
            device = MemorySegment.NULL;
        }
        if (!isNull(surface)) {
            vkDestroySurfaceKHR(instance, surface, MemorySegment.NULL);
            surface = MemorySegment.NULL;
        }
        if (!isNull(instance)) {
            vkDestroyInstance(instance, MemorySegment.NULL);
            instance = MemorySegment.NULL;
        }
        if (!isNull(window)) {
            Glfw.destroyWindow(window);
            window = MemorySegment.NULL;
        }
        Glfw.terminate();
        arena.close();
    }

    private void destroyBuffer(MemorySegment buffer, MemorySegment memory) {
        if (!isNull(buffer) && !isNull(device)) {
            vkDestroyBuffer(device, buffer, MemorySegment.NULL);
        }
        if (!isNull(memory) && !isNull(device)) {
            vkFreeMemory(device, memory, MemorySegment.NULL);
        }
    }

    private static boolean isNull(MemorySegment segment) {
        return segment == null || segment.equals(MemorySegment.NULL);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void check(int result, String operation) {
        if (result != VK_SUCCESS()) {
            throw new VulkanException(operation + " failed with VkResult " + result);
        }
    }

    private record BufferAllocation(MemorySegment buffer, MemorySegment memory, long size) {
    }

    private record ImageAllocation(MemorySegment image, MemorySegment memory) {
    }

    private record QueueFamilyIndices(int graphicsFamily, int presentFamily) {
        boolean complete() {
            return graphicsFamily >= 0 && presentFamily >= 0;
        }
    }

    private record SwapchainSupportDetails(
        MemorySegment capabilities,
        MemorySegment formats,
        int formatCount,
        MemorySegment presentModes,
        int presentModeCount
    ) {
        boolean usable() {
            return formatCount > 0 && presentModeCount > 0;
        }
    }

    private record SurfaceFormatChoice(int format, int colorSpace) {
    }

    private record ExtentChoice(MemorySegment segment) {
    }

    private record VertexLayoutDescription(MemorySegment bindingDescription, int attributeCount) {
    }
}
