cmake_minimum_required(VERSION 3.22.1)
project(ytextract_jni C)

# Cầu nối JNI mỏng: không link trực tiếp libytextract.so (build bởi Go/CI)
# mà resolve YtExtract/YtFree lúc chạy bằng dlopen/dlsym.
add_library(ytextract_jni SHARED ytextract_jni.c)

find_library(log-lib log)
target_link_libraries(ytextract_jni ${log-lib} dl)
