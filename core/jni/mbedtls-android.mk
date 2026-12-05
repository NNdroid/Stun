# Mbed TLS crypto primitives for QUIC Initial packet protection.
JNI_ROOT := $(LOCAL_PATH)
MBEDTLS_ROOT := $(JNI_ROOT)/mbedtls
include $(CLEAR_VARS)
LOCAL_PATH := $(MBEDTLS_ROOT)
LOCAL_MODULE := mbedcrypto
LOCAL_SRC_FILES := $(patsubst $(MBEDTLS_ROOT)/%,%,$(wildcard $(MBEDTLS_ROOT)/library/*.c))
LOCAL_C_INCLUDES := $(MBEDTLS_ROOT)/include
include $(BUILD_STATIC_LIBRARY)
LOCAL_PATH := $(JNI_ROOT)
