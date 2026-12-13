cmake_minimum_required(VERSION 3.22)
project(wristhyme_lx C)

add_library(wristhyme_lx SHARED
    lx_bridge.c
    quickjs/quickjs.c
    quickjs/cutils.c
    quickjs/dtoa.c
    quickjs/libregexp.c
    quickjs/libunicode.c
)
file(STRINGS quickjs/VERSION QUICKJS_VERSION LIMIT_COUNT 1)
target_compile_definitions(wristhyme_lx PRIVATE _GNU_SOURCE CONFIG_VERSION="${QUICKJS_VERSION}")
target_compile_options(wristhyme_lx PRIVATE -fvisibility=hidden)
target_link_libraries(wristhyme_lx PRIVATE m)
