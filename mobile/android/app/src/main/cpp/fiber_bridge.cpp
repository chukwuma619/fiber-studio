#include <jni.h>

#include "fiber_ffi.h"

extern "C" JNIEXPORT jstring JNICALL
Java_com_ebube_fiberstudio_FiberNative_nativeVersion(JNIEnv *env, jclass) {
    const char *version = fiber_version();
    return env->NewStringUTF(version != nullptr ? version : "unknown");
}
