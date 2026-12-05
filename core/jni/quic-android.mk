# Shared QUIC parser, Initial crypto and per-flow state manager.
JNI_ROOT := $(LOCAL_PATH)
QUIC_ROOT := $(JNI_ROOT)/hev-socks5-tunnel/src
include $(CLEAR_VARS)
LOCAL_PATH := $(JNI_ROOT)
LOCAL_MODULE := hev-quic
LOCAL_SRC_FILES := \
    hev-socks5-tunnel/src/hev-domain-sniff.c \
    hev-socks5-tunnel/src/hev-quic-sniff.c \
    hev-socks5-tunnel/src/hev-quic-flow.c
LOCAL_C_INCLUDES := $(QUIC_ROOT) $(JNI_ROOT)/mbedtls/include
LOCAL_STATIC_LIBRARIES := mbedcrypto
include $(BUILD_STATIC_LIBRARY)
LOCAL_PATH := $(JNI_ROOT)
