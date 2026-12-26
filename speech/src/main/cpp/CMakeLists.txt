cmake_minimum_required(VERSION 3.22)
project(retrieve_speech LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# whisper.cpp (MIT), pinned to a commit so a moved tag can't change what is built.
include(FetchContent)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_METAL OFF CACHE BOOL "" FORCE)
set(GGML_BLAS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
FetchContent_Declare(whisper
    GIT_REPOSITORY https://github.com/ggml-org/whisper.cpp.git
    GIT_TAG 96ec4d9823e9d0211944172da35f9f29134af990) # v1.9.6
FetchContent_MakeAvailable(whisper)

add_library(speech_core STATIC transcriber.cpp)
target_include_directories(speech_core PUBLIC ${CMAKE_CURRENT_SOURCE_DIR})
target_link_libraries(speech_core PRIVATE whisper)
target_compile_options(speech_core PRIVATE -Wall -Wextra)

if(ANDROID)
    add_library(retrieve_speech SHARED speech_jni.cpp)
    target_link_libraries(retrieve_speech PRIVATE speech_core whisper android log)
else()
    add_executable(speech_cli speech_cli.cpp)
    target_link_libraries(speech_cli PRIVATE speech_core)
endif()
