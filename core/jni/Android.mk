LOCAL_PATH := $(call my-dir)

include $(LOCAL_PATH)/mbedtls-android.mk
include $(LOCAL_PATH)/quic-android.mk

# Include local-native-lib bridge
include $(call all-subdir-makefiles)
