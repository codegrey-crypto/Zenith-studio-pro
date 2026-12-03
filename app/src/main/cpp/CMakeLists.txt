cmake_minimum_required(VERSION 3.22.1)
project("zenith_effects_simd")

# Enforce Android 15+ (API 35+) 16 KB Virtual Memory Page Size Alignment
# Prevents crashes when loading native .so shared libraries on 16 KB page-size kernels.
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")
set(CMAKE_EXE_LINKER_FLAGS "${CMAKE_EXE_LINKER_FLAGS} -Wl,-z,max-page-size=16384")

add_compile_options(-O3 -ffast-math -Wall)

# Ensure all targets inherit 16,384-byte ELF LOAD segment alignment
add_link_options("-Wl,-z,max-page-size=16384")
