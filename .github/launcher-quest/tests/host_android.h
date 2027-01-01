// Only for checking xr.cpp on a computer; never part of the app.
#pragma once
#include <jni.h>
#include <cstdint>
struct AndroidBitmapInfo{uint32_t width,height,stride;int32_t format;uint32_t flags;};
inline int AndroidBitmap_getInfo(JNIEnv*,jobject,AndroidBitmapInfo*){return 0;}inline int AndroidBitmap_lockPixels(JNIEnv*,jobject,void**){return 0;}inline int AndroidBitmap_unlockPixels(JNIEnv*,jobject){return 0;}
#define ANDROID_LOG_INFO 4
#define ANDROID_LOG_ERROR 6
inline int __android_log_print(int,const char*,const char*,...){return 0;}
