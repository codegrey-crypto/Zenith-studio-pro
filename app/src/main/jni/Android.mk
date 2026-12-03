LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)

LOCAL_MODULE := zenith_effects_simd
LOCAL_CFLAGS := -O3 -ffast-math -Wall
# Enforce Android 15+ (API 35+) 16 KB Virtual Memory Page Size Alignment
LOCAL_LDFLAGS += -Wl,-z,max-page-size=16384

include $(BUILD_SHARED_LIBRARY)
