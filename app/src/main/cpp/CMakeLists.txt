cmake_minimum_required(VERSION 3.22.1)

project("vision_engine")

# Set C++ standard
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Find OpenCV if present in NDK or system directory
# Option: set(OpenCV_DIR "path/to/OpenCV-android-sdk/sdk/native/jni")
find_package(OpenCV QUIET)

add_library(
    vision_engine
    SHARED
    vision_engine.cpp
)

find_library(
    log-lib
    log
)

if(OpenCV_FOUND)
    message(STATUS "OpenCV found version: ${OpenCV_VERSION}")
    include_directories(${OpenCV_INCLUDE_DIRS})
    target_link_libraries(
        vision_engine
        ${OpenCV_LIBS}
        ${log-lib}
        jnigraphics
    )
else()
    message(STATUS "OpenCV package not found in standard CMake search path. Building with embedded high-performance vision & homography engine.")
    target_link_libraries(
        vision_engine
        ${log-lib}
        jnigraphics
    )
endif()
