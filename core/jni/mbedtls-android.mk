# Build the Mbed TLS crypto primitives used by QUIC Initial decryption.
MBEDTLS_ROOT := $(abspath $(TOP_PATH)/../mbedtls)
LOCAL_PATH := $(MBEDTLS_ROOT)
include $(CLEAR_VARS)
LOCAL_MODULE := mbedcrypto
LOCAL_SRC_FILES := $(patsubst $(MBEDTLS_ROOT)/%,%,$(wildcard $(MBEDTLS_ROOT)/library/*.c))
LOCAL_C_INCLUDES := $(MBEDTLS_ROOT)/include
include $(BUILD_STATIC_LIBRARY)
LOCAL_PATH := $(TOP_PATH)
