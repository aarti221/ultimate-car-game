// Strada Vulkan support probe.
//
// EXPERIMENTAL: this library validates that Vulkan actually works on the
// device (instance creation, physical device enumeration, graphics queue
// discovery and logical device creation) and reports the GPU name back to
// Java. It does not render frames yet; the frame loop is OpenGL ES 3.0.
// See docs/FEATURE_PARITY.md item R2.
//
// The probe is deliberately defensive: every Vulkan call is checked and any
// failure cleans up and returns nullptr, so a broken driver can never crash
// the game here.

#include <jni.h>
#include <vulkan/vulkan.h>

#include <cstdint>
#include <vector>

namespace {

bool createInstance(VkInstance* outInstance) {
    VkApplicationInfo appInfo{};
    appInfo.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    appInfo.pApplicationName = "StradaVulkanProbe";
    appInfo.applicationVersion = VK_MAKE_VERSION(0, 1, 0);
    appInfo.pEngineName = "Strada";
    appInfo.engineVersion = VK_MAKE_VERSION(0, 1, 0);
    appInfo.apiVersion = VK_API_VERSION_1_0;

    VkInstanceCreateInfo createInfo{};
    createInfo.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    createInfo.pApplicationInfo = &appInfo;
    return vkCreateInstance(&createInfo, nullptr, outInstance) == VK_SUCCESS;
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_strada_game_graphics_VulkanRenderer_nativeProbe(JNIEnv* env, jclass /*clazz*/) {
    VkInstance instance = VK_NULL_HANDLE;
    if (!createInstance(&instance)) {
        return nullptr;
    }

    uint32_t deviceCount = 0;
    VkResult result = vkEnumeratePhysicalDevices(instance, &deviceCount, nullptr);
    if (result != VK_SUCCESS || deviceCount == 0) {
        vkDestroyInstance(instance, nullptr);
        return nullptr;
    }

    std::vector<VkPhysicalDevice> devices(deviceCount);
    result = vkEnumeratePhysicalDevices(instance, &deviceCount, devices.data());
    if (result != VK_SUCCESS) {
        vkDestroyInstance(instance, nullptr);
        return nullptr;
    }

    // Prefer the first device that exposes a graphics queue.
    VkPhysicalDevice chosen = VK_NULL_HANDLE;
    uint32_t graphicsFamily = UINT32_MAX;
    VkPhysicalDeviceProperties chosenProps{};
    for (VkPhysicalDevice device : devices) {
        uint32_t queueCount = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(device, &queueCount, nullptr);
        std::vector<VkQueueFamilyProperties> queues(queueCount);
        vkGetPhysicalDeviceQueueFamilyProperties(device, &queueCount, queues.data());
        for (uint32_t i = 0; i < queueCount; ++i) {
            if ((queues[i].queueFlags & VK_QUEUE_GRAPHICS_BIT) != 0) {
                chosen = device;
                graphicsFamily = i;
                vkGetPhysicalDeviceProperties(device, &chosenProps);
                break;
            }
        }
        if (chosen != VK_NULL_HANDLE) break;
    }
    if (chosen == VK_NULL_HANDLE) {
        vkDestroyInstance(instance, nullptr);
        return nullptr;
    }

    float priority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{};
    queueInfo.sType = VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO;
    queueInfo.queueFamilyIndex = graphicsFamily;
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &priority;

    VkDeviceCreateInfo deviceInfo{};
    deviceInfo.sType = VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO;
    deviceInfo.queueCreateInfoCount = 1;
    deviceInfo.pQueueCreateInfos = &queueInfo;

    VkDevice device = VK_NULL_HANDLE;
    result = vkCreateDevice(chosen, &deviceInfo, nullptr, &device);
    if (result != VK_SUCCESS) {
        vkDestroyInstance(instance, nullptr);
        return nullptr;
    }

    jstring name = env->NewStringUTF(chosenProps.deviceName);
    vkDestroyDevice(device, nullptr);
    vkDestroyInstance(instance, nullptr);
    return name;
}
