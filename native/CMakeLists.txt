cmake_minimum_required(VERSION 3.22.1)
project(grammarkey_llama CXX C)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(NOT DEFINED LLAMA_SRC_DIR)
  set(LLAMA_SRC_DIR "/workspace/build/llama.cpp")
endif()

set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_CURL OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

add_subdirectory(${LLAMA_SRC_DIR} llama_build)

add_library(grammarkey-llama SHARED ${CMAKE_CURRENT_SOURCE_DIR}/llama_jni.cpp)
target_include_directories(grammarkey-llama PRIVATE
  ${LLAMA_SRC_DIR}/include
  ${LLAMA_SRC_DIR}/ggml/include
)
target_link_libraries(grammarkey-llama PRIVATE llama ggml)
target_compile_options(grammarkey-llama PRIVATE -O3 -fvisibility=hidden)

# Android 15 devices with 16 KB memory pages refuse to load a library whose
# segments are aligned to 4 KB, so every object is linked for 16 KB pages.
target_link_options(grammarkey-llama PRIVATE
  -Wl,-z,max-page-size=16384
  -Wl,-z,common-page-size=16384
)
target_link_options(llama PRIVATE
  -Wl,-z,max-page-size=16384
  -Wl,-z,common-page-size=16384
)
target_link_options(ggml PRIVATE
  -Wl,-z,max-page-size=16384
  -Wl,-z,common-page-size=16384
)
