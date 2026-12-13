cmake_minimum_required(VERSION 3.22.1)
project(pikafish_android LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

file(GLOB PIKAFISH_SOURCES
    CONFIGURE_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/pikafish/*.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/pikafish/**/*.cpp"
)
list(REMOVE_ITEM PIKAFISH_SOURCES
    "${CMAKE_CURRENT_SOURCE_DIR}/pikafish/main.cpp"
)
list(FILTER PIKAFISH_SOURCES EXCLUDE REGEX ".*/universal/.*")

add_library(pikafish_native SHARED
    pikafish_jni.cpp
    ${PIKAFISH_SOURCES}
)

target_include_directories(pikafish_native PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/pikafish"
)

target_compile_options(pikafish_native PRIVATE
    -O3
    -DIS_64BIT
    -DUSE_NEON=8
    -pthread
)

target_link_libraries(pikafish_native
    android
    log
    c++_shared
)
