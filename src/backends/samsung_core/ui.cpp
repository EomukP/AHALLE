// SPDX-License-Identifier: GPL-2.0-only
#ifndef AHALLE_HAL_ONLY
#include <jni.h>
#include "table.h"
#include "layout.h"
#include "settings.h"
#include "coexist.h"
#include "aptx_ll_native.h"
extern "C" __attribute__((visibility("hidden"))) void ahalle_anchor();
extern "C" jobject tramp_new_type(void *, int);
extern "C" jobjectArray tramp_supported(JNIEnv *, jobject);
extern "C" ahalle::Vector tramp_prepare(JNIEnv *, jobjectArray);
extern "C" uint8_t tramp_user(void *, const uint8_t *, const uint8_t *, const uint8_t *, bool,
                              uint8_t *, bool *, bool *, bool *);
extern "C" uint8_t ahalle_user(void *codec, const uint8_t *user, const uint8_t *audio,
                            const uint8_t *peer, bool capability, uint8_t *out, bool *input,
                            bool *output, bool *updated) {
    bool ll_switch = *(uint32_t *)user == ahalle::ll::kPrivateIndex && !ahalle::ll::proxy(peer);
    uint8_t ll_peer[20];
    if (*(uint32_t *)user == ahalle::ll::kPrivateIndex) {
        if (!ahalle::ll::user_peer(codec, peer, ll_peer))
            return 0x29;
        peer = ll_peer;
    }
    uint8_t status = tramp_user(codec, user, audio, peer, capability, out, input, output, updated);
    if (status == 0 && ll_switch) {
        if (output)
            *output = true;
        if (updated)
            *updated = true;
    }
    if (status == 0 && *(uint32_t *)user == ahalle::kPrivateAdaptive &&
        ahalle::consume_settings_change()) {
        if (input)
            *input = true;
        if (output)
            *output = true;
        if (updated)
            *updated = true;
    }
    return status;
}
extern "C" void tramp_callback(void *, uint8_t *, ahalle::Vector *, ahalle::Vector *, unsigned, unsigned);
extern "C" void *memcpy(void *, const void *, size_t);
#ifdef AHALLE_UI_TEST_BASE
extern "C" uintptr_t ahalle_test_ui_base();
static uintptr_t base() { return ahalle_test_ui_base(); }
#else
static uintptr_t base() { return (uintptr_t)&ahalle_anchor - 0x2000000; }
#endif
static constexpr jint kAdaptiveIndex = 7;
static constexpr jlong kAdaptiveId = 0xad00d7ffLL;
static jobject named_type(JNIEnv *env, int index) {
    auto *meta = (uintptr_t *)(base() + ahalle_table.ui_meta);
    if (!env || !meta[0] || !meta[1])
        return nullptr;
    jstring name = env->NewStringUTF(
        (index == ahalle::ll::kPublicIndex || index == ahalle::ll::kPrivateIndex) ? "aptX LL"
        : index == ahalle::kPublicLossless                                     ? "aptX Lossless"
        : index == ahalle::kPrivateAdaptive                                    ? "aptX Adaptive"
        : index == 3                                                        ? "aptX HD"
                                                                            : "aptX");
    if (!name)
        return nullptr;
    jvalue args[3]{};
    args[0].i = index == ahalle::ll::kPrivateIndex  ? ahalle::ll::kPublicIndex
                : index == ahalle::kPrivateAdaptive ? kAdaptiveIndex
                                                 : index;
    args[1].j = (index == ahalle::ll::kPublicIndex || index == ahalle::ll::kPrivateIndex)
                    ? ahalle::ll::kPublicId
                : index == ahalle::kPublicLossless  ? ahalle::kPublicLosslessId
                : index == ahalle::kPrivateAdaptive ? kAdaptiveId
                : index == 3                     ? 0x2400d7ffLL
                                                 : 0x01004fffLL;
    args[2].l = name;
    jobject result = env->NewObjectA((jclass)meta[0], (jmethodID)meta[1], args);
    env->DeleteLocalRef(name);
    return result;
}
extern "C" jobject ahalle_new_type(void *callback_env, int index) {
    if (index == ahalle::ll::kPrivateIndex || index == ahalle::ll::kPublicIndex ||
        index == ahalle::kPublicLossless || index == ahalle::kPrivateAdaptive || index == 2 || index == 3)
        return named_type(*(JNIEnv **)callback_env, index);
    return tramp_new_type(callback_env, index);
}
extern "C" jobjectArray ahalle_supported(JNIEnv *env, jobject object) {
    jobjectArray result = tramp_supported(env, object);
    if (!result)
        return result;
    auto *v = (ahalle::Vector *)(base() + ahalle_table.ui_vector);
    uintptr_t count = ((uintptr_t)v->end - (uintptr_t)v->begin) / 128;
    if (!v->begin || count > 32 || (uintptr_t)v->end < (uintptr_t)v->begin)
        return result;
    jsize length = env->GetArrayLength(result);
    bool found = false, found_ll = false;
    for (uintptr_t i = 0; i < count; i++)
        if (*(uint32_t *)(v->begin + i * 128 + 0x38) == ahalle::ll::kPrivateIndex)
            found_ll = true;
    for (uintptr_t i = 0; i < count; i++)
        if (*(uint32_t *)(v->begin + i * 128 + 0x38) == ahalle::kPrivateAdaptive)
            found = true;
    for (uintptr_t i = 0; i < count && i < (uintptr_t)length; i++)
        if (*(uint32_t *)(v->begin + i * 128 + 0x38) == ahalle::kPrivateAdaptive ||
            *(uint32_t *)(v->begin + i * 128 + 0x38) == ahalle::ll::kPrivateIndex ||
            *(uint32_t *)(v->begin + i * 128 + 0x38) == 2 ||
            *(uint32_t *)(v->begin + i * 128 + 0x38) == 3) {
            jobject type = named_type(env, *(uint32_t *)(v->begin + i * 128 + 0x38));
            if (!type)
                return result;
            env->SetObjectArrayElement(result, (jsize)i, type);
            env->DeleteLocalRef(type);
        }
    if (!found) {
        auto *meta = (uintptr_t *)(base() + ahalle_table.ui_meta);
        jobjectArray extended = env->NewObjectArray(length + 2, (jclass)meta[0], nullptr);
        if (!extended)
            return result;
        for (jsize i = 0; i < length; i++) {
            jobject item = env->GetObjectArrayElement(result, i);
            env->SetObjectArrayElement(extended, i, item);
            env->DeleteLocalRef(item);
        }
        jobject type = named_type(env, ahalle::kPrivateAdaptive);
        if (!type)
            return result;
        env->SetObjectArrayElement(extended, length, type);
        env->DeleteLocalRef(type);
        type = named_type(env, ahalle::kPublicLossless);
        if (!type)
            return result;
        env->SetObjectArrayElement(extended, length + 1, type);
        env->DeleteLocalRef(type);
        env->DeleteLocalRef(result);
        result = extended;
    } else {
        auto *meta = (uintptr_t *)(base() + ahalle_table.ui_meta);
        jobjectArray extended = env->NewObjectArray(length + 1, (jclass)meta[0], nullptr);
        if (!extended)
            return result;
        for (jsize i = 0; i < length; i++) {
            jobject item = env->GetObjectArrayElement(result, i);
            env->SetObjectArrayElement(extended, i, item);
            env->DeleteLocalRef(item);
        }
        jobject type = named_type(env, ahalle::kPublicLossless);
        if (!type)
            return result;
        env->SetObjectArrayElement(extended, length, type);
        env->DeleteLocalRef(type);
        env->DeleteLocalRef(result);
        result = extended;
    }
    if (found_ll)
        return result;
    auto *llmeta = (uintptr_t *)(base() + ahalle_table.ui_meta);
    jsize llcount = env->GetArrayLength(result);
    jobjectArray with_ll = env->NewObjectArray(llcount + 1, (jclass)llmeta[0], nullptr);
    if (!with_ll)
        return result;
    for (jsize i = 0; i < llcount; i++) {
        jobject item = env->GetObjectArrayElement(result, i);
        env->SetObjectArrayElement(with_ll, i, item);
        env->DeleteLocalRef(item);
    }
    jobject lltype = named_type(env, ahalle::ll::kPublicIndex);
    if (!lltype)
        return result;
    env->SetObjectArrayElement(with_ll, llcount, lltype);
    env->DeleteLocalRef(lltype);
    env->DeleteLocalRef(result);
    return with_ll;
}
extern "C" ahalle::Vector ahalle_prepare(JNIEnv *env, jobjectArray configs) {
    ahalle::Vector v = tramp_prepare(env, configs);
    uintptr_t n = (uintptr_t)v.end - (uintptr_t)v.begin;
    if (!v.begin || n > 32 * 64 || n % 64)
        return v;
    for (uint8_t *p = v.begin; p < v.end; p += 64)
        if (*(uint32_t *)p == ahalle::ll::kPublicIndex) {
            unsigned rate = *(uint32_t *)(p + 8), bits = *(uint32_t *)(p + 12),
                     channels = *(uint32_t *)(p + 16);
            if ((rate && rate != 1 && rate != 2) || (bits && bits != 1) ||
                (channels && channels != 2)) {
                *(uint32_t *)p = 1000000;
                continue;
            }
            *(uint32_t *)p = ahalle::ll::kPrivateIndex;
            if (!rate)
                *(uint32_t *)(p + 8) = 2;
            if (!bits)
                *(uint32_t *)(p + 12) = 1;
            for (unsigned off = 24; off < 56; off += 8)
                *(uint64_t *)(p + off) = 0;
        }
    for (uint8_t *p = v.begin; p < v.end; p += 64)
        if (*(uint32_t *)p == kAdaptiveIndex || *(uint32_t *)p == ahalle::kPublicLossless) {
            bool lossless = *(uint32_t *)p == ahalle::kPublicLossless;
            unsigned r = *(uint32_t *)(p + 8), b = *(uint32_t *)(p + 12);
            uint64_t mode = *(uint64_t *)(p + 24);
            int selected_mode = lossless ? ahalle::kModeLossless
                                : mode
                                    ? (mode == 4096 || mode == 12288 ? 4096
                                       : mode == 8192                ? 8192
                                                                     : 0)
                                    : (ahalle::current_mode() == 12288 ? 4096 : ahalle::current_mode());
            // Selecting Adaptive must leave the separate Lossless entry, including rate=NONE.
            if (!lossless && mode == 0)
                selected_mode = ahalle::current_mode() == 12288 ? 4096 : ahalle::current_mode();
            int hz = selected_mode == 12288 ? 44100
                     : r                    ? (r == 8                    ? 96000
                                               : r == 2                  ? 48000
                                               : r == 1 && ahalle::kR2 == 3 ? 44100
                                                                         : 0)
                                            : ahalle::current_rate();
            // Lossless's public 16-bit value describes CD precision, not the DSP PCM container.
            // Normalize the UI alias here; all native/HAL/DSP input remains PCM24.
            int bits = lossless ? 24 : b ? (b == 2 ? 24 : b == 1 ? 16 : 0) : 24;
            // Samsung consumes local restart flags before asynchronous HAL/AVDTP application.
            // A retry must traverse its deferred device reconfigure path even when our desired
            // values already match. Only an explicit user selection gets a fresh HD clock;
            // startup/capability vectors retain idempotent settings.
            bool retryable = *(uint32_t *)(p + 4) == 1000000 && (r || mode || lossless);
            if (!ahalle::request_settings(hz, bits, selected_mode, retryable)) {
                *(uint32_t *)p = 1000000;
                continue;
            }
            *(uint32_t *)p = ahalle::kPrivateAdaptive;
            if (r || mode || lossless || ahalle::current_mode() == 4096)
                *(uint64_t *)(p + 48) = ahalle::kRequestDescriptor |
                                        ((r && selected_mode != 12288) ? 0x100 : 0) |
                                        (hz == 96000   ? 1
                                         : hz == 44100 ? 2
                                                       : 0) |
                                        (selected_mode == 8192    ? 4
                                         : selected_mode == 12288 ? 8
                                                                  : 0);
            // Toggle the private HD 44.1/48k clock to trigger reconfiguration; wire/HAL carry the
            // actual rate.
            if (*(uint32_t *)(p + 8))
                *(uint32_t *)(p + 8) = ahalle::proxy_rate();
            if (*(uint32_t *)(p + 12))
                *(uint32_t *)(p + 12) = 2;
        }
    return v;
}
static ahalle::Vector copy_caps(ahalle::Vector *src, uint8_t *dst, bool selectable) {
    uintptr_t n = (uintptr_t)src->end - (uintptr_t)src->begin;
    if (!src->begin || n > 32 * 64 || n % 64)
        return *src;
    memcpy(dst, src->begin, n);
    uintptr_t extra = 0;
    for (uintptr_t i = 0; i < n; i += 64)
        if (*(uint32_t *)(dst + i) == ahalle::ll::kPrivateIndex) {
            *(uint32_t *)(dst + i) = ahalle::ll::kPublicIndex;
            *(uint64_t *)(dst + i + 48) = 0;
        }
    for (uintptr_t i = 0; i < n; i += 64)
        if (*(uint32_t *)(dst + i) == ahalle::kPrivateAdaptive) {
            uint64_t d = *(uint64_t *)(dst + i + 48);
            unsigned rates = ahalle::kR2 == 3 ? 11 : ahalle::kR2 ? 10 : 2;
            if (selectable)
                rates = ahalle::descriptor_valid(d) ? ahalle::proxy_caps((d >> 8) & 255) : 0;
            *(uint32_t *)(dst + i + 8) = rates;
            *(uint32_t *)(dst + i + 12) = 2;
            *(uint64_t *)(dst + i + 48) = 0;
            if (selectable && ahalle::descriptor_valid(d))
                *(uint64_t *)(dst + i + 40) = ahalle::proxy_r22((d >> 8) & 255) ? 0x2000 : 0x1000;
            if (ahalle::kR2 == 3 && !extra &&
                (!selectable ||
                 (ahalle::descriptor_valid(d) && ahalle::proxy_r22((d >> 8) & 255) && (rates & 1)))) {
                uint8_t *alias = dst + n;
                memcpy(alias, dst + i, 64);
                *(uint32_t *)alias = ahalle::kPublicLossless;
                *(uint32_t *)(alias + 8) = 1;
                *(uint32_t *)(alias + 12) = 1;
                *(uint64_t *)(alias + 24) = ahalle::kModeLossless;
                extra = 64;
            }
        }
    return {dst, dst + n + extra, dst + n + extra};
}
extern "C" void ahalle_callback(void *addr, uint8_t *cfg, ahalle::Vector *local, ahalle::Vector *selectable,
                             unsigned arg4, unsigned arg5) {
    alignas(16) uint8_t current[64], l[33 * 64], s[33 * 64];
    memcpy(current, cfg, 64);
    if (*(uint32_t *)current == ahalle::ll::kPrivateIndex) {
        *(uint32_t *)current = ahalle::ll::kPublicIndex;
        *(uint64_t *)(current + 48) = 0;
    }
    if (*(uint32_t *)current == ahalle::kPrivateAdaptive) {
        uint64_t d = *(uint64_t *)(current + 48);
        if (ahalle::descriptor_valid(d) && ((d >> 8) & 255) < 64) {
            int rate = ahalle::flags_rate(d & 15);
            *(uint32_t *)(current + 8) = rate == 96000 ? 8 : rate == 44100 ? 1 : 2;
            *(uint32_t *)(current + 12) = ahalle::flags_mode(d & 15) == ahalle::kModeLossless ? 1 : 2;
            if (ahalle::flags_mode(d & 15) == ahalle::kModeLossless)
                *(uint32_t *)current = ahalle::kPublicLossless;
            *(uint64_t *)(current + 24) = ahalle::flags_mode(d & 15);
            *(uint64_t *)(current + 40) = ahalle::proxy_r22((d >> 8) & 255) ? 0x2000 : 0x1000;
        }
        *(uint64_t *)(current + 48) = 0;
    }
    ahalle::Vector lc = copy_caps(local, l, false), sc = copy_caps(selectable, s, true);
    // Disassembly confirms these three incoming value parameters are not freed by the callee.
    tramp_callback(addr, current, &lc, &sc, arg4, arg5);
}
#endif
