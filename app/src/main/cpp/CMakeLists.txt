cmake_minimum_required(VERSION 3.22.1)
project("hybrid_20_audio")

add_subdirectory(oboe)

add_library(hybrid_audio SHARED
        AudioEngine.cpp
        jni_bridge.cpp)

target_link_libraries(hybrid_audio
        oboe
        android
        log)