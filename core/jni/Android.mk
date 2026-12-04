JNI_ROOT := $(call my-dir)
LOCAL_PATH := $(JNI_ROOT)

include $(JNI_ROOT)/mbedtls-android.mk
include $(JNI_ROOT)/quic-android.mk

# Include the executable modules explicitly. ndk-build's
# all-subdir-makefiles() does not reliably discover modules below a Git
# submodule in every standalone NDK invocation (NDK_PROJECT_PATH=null).
# Explicit includes also make the expected APP_MODULES deterministic.
LOCAL_PATH := $(JNI_ROOT)
include $(JNI_ROOT)/hev-socks5-tproxy/Android.mk

LOCAL_PATH := $(JNI_ROOT)
include $(JNI_ROOT)/sockmark/Android.mk
