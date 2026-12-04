LOCAL_PATH := $(call my-dir)

include $(LOCAL_PATH)/mbedtls-android.mk
include $(LOCAL_PATH)/quic-android.mk

# Included Android.mk files may overwrite LOCAL_PATH. Restore the root JNI
# directory before discovering child modules; otherwise all-subdir-makefiles
# searches from the last dependency directory and silently finds no targets.
LOCAL_PATH := $(call my-dir)

# Include local-native-lib bridge and native executable modules (including
# the hev-socks5-tproxy git submodule and the local sockmark helper).
include $(call all-subdir-makefiles)
