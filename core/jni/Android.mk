JNI_ROOT := $(call my-dir)
LOCAL_PATH := $(JNI_ROOT)

include $(JNI_ROOT)/mbedtls-android.mk
include $(JNI_ROOT)/quic-android.mk

# TTunnelService loads this shared library at runtime via System.loadLibrary().
# It must be an explicit top-level include; otherwise removing recursive
# subdirectory discovery silently omits libhev-socks5-tunnel.so from the AAR.
LOCAL_PATH := $(JNI_ROOT)
include $(JNI_ROOT)/hev-socks5-tunnel/Android.mk

# Include the executable modules explicitly. ndk-build's
# all-subdir-makefiles() does not reliably discover modules below a Git
# submodule in every standalone NDK invocation (NDK_PROJECT_PATH=null).
# Explicit includes also make the expected APP_MODULES deterministic.
LOCAL_PATH := $(JNI_ROOT)
include $(JNI_ROOT)/hev-socks5-tproxy/Android.mk

LOCAL_PATH := $(JNI_ROOT)
include $(JNI_ROOT)/sockmark/Android.mk
