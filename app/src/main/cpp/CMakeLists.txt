cmake_minimum_required(VERSION 3.22.1)
project(strada_vulkan)

add_library(strada_vulkan SHARED strada_vulkan.cpp)

find_library(log-lib log)
find_library(android-lib android)

# libvulkan is part of the platform since API 24; the NDK provides the
# headers and link stub. minSdk is 26, so direct linking is safe.
target_link_libraries(strada_vulkan ${log-lib} ${android-lib} vulkan)
