// SPDX-License-Identifier: GPL-2.0-only
#ifndef AHALLE_HAL_ONLY
#include "coexist.h"
#include "table.h"
#include "aptx_ll_native.h"
#include "settings.h"
#include <stddef.h>
extern "C" __attribute__((visibility("hidden"))) void ahalle_anchor();
extern "C" void *tramp_factory(int, int);
extern "C" bool tramp_supported_ss(int);
extern "C" int tramp_source_index(const uint8_t *);
extern "C" int tramp_vendor_source_index(const uint8_t *);
extern "C" uint64_t tramp_provider_index(const uint8_t *);
extern "C" bool tramp_init_codec(int, void *);
extern "C" void *memcpy(void *, const void *, size_t);
static uintptr_t base() { return (uintptr_t)&ahalle_anchor - 0x2000000; }
static uintptr_t adaptive_vtable[13];
static uint8_t vlock;
static void fix(void *obj) {
    auto *p = (uint8_t *)obj;
    *(uint32_t *)(p + 0x30) = ahalle::kPrivateAdaptive;
    *(uint64_t *)(p + 0x38) = 0xad00d7ff;
    const char name[] = "aptX Adaptive";
    p[0x40] = 26;
    for (unsigned i = 0; i < sizeof name; i++)
        p[0x41 + i] = name[i];
    for (unsigned off = 0x60; off <= 0x160; off += 0x40)
        *(uint32_t *)(p + off) = ahalle::kPrivateAdaptive;
    for (unsigned off = 0x1a0; off <= 0x1c8; off += 20)
        ahalle::mark_proxy(p + off);
}
extern "C" uint8_t ahalle_adaptive_set(void *obj, const uint8_t *peer, bool capability, uint8_t *out) {
    if (!ahalle::proxy_codec(peer))
        return 0x29;
    auto *p = (uint8_t *)obj;
    uint8_t flags;
    uint64_t saved_caps = *(uint64_t *)(p + 0x110);
    uint8_t cap_slot = peer[12];
    if (ahalle::proxy_is_selection(cap_slot) && ahalle::descriptor_valid(saved_caps) &&
        ahalle::proxy_caps((saved_caps >> 8) & 255) &&
        !ahalle::proxy_is_selection((saved_caps >> 8) & 255))
        cap_slot = (saved_caps >> 8) & 255;
    uint64_t request = *(uint64_t *)(p + 0x150);
    bool explicit_request = (request & 0xffffffff00000000ULL) == ahalle::kRequestDescriptor &&
                            ahalle::flags_valid(request & 15);
    int rate = explicit_request ? ahalle::flags_rate(request & 15) : ahalle::current_rate();
    int mode = explicit_request ? ahalle::flags_mode(request & 15) : ahalle::current_mode();
    if (explicit_request && (request & 0x100)) {
        unsigned want = rate == 96000 ? 8 : rate == 44100 ? 1 : 2;
        if (!(ahalle::proxy_caps(cap_slot) & want))
            return 0xc4;
    }
    if (explicit_request && mode == ahalle::kModeLossless &&
        (!(ahalle::proxy_caps(cap_slot) & 1) || !ahalle::proxy_r22(cap_slot)))
        return 0xc4;
    if (!ahalle::proxy_choose((capability || explicit_request) ? cap_slot : peer[12], rate, mode,
                           &flags))
        return 0x29;
    auto original = (uint8_t (*)(void *, const uint8_t *, bool, uint8_t *))(base() + ahalle_table.aptx_hd_set_config);
    uint8_t result = original(obj, peer, capability, out);
    fix(obj);
    if (result == 0) {
        if (out)
            ahalle::set_proxy(out, cap_slot, flags);
        ahalle::set_proxy(p + 0x1a0, cap_slot, flags);
        *(uint64_t *)(p + 0x90) = ahalle::descriptor(p + 0x1a0);
        *(uint64_t *)(p + 0x78) = ahalle::flags_mode(flags);
        *(uint64_t *)(p + 0x110) = ahalle::kDescriptor | (uint64_t(cap_slot) << 8);
    }
    return result;
}
extern "C" bool ahalle_adaptive_peer(void *obj, const uint8_t *peer) {
    if (!ahalle::proxy_codec(peer))
        return false;
    auto original = (bool (*)(void *, const uint8_t *))(base() + ahalle_table.aptx_hd_set_peer_caps);
    uint64_t saved = *(uint64_t *)((uint8_t *)obj + 0x110);
    bool result = original(obj, peer);
    fix(obj);
    if (result) {
        bool retain = ahalle::proxy_is_selection(peer[12]) && ahalle::descriptor_valid(saved) &&
                      ahalle::proxy_caps((saved >> 8) & 255) &&
                      !ahalle::proxy_is_selection((saved >> 8) & 255);
        *(uint64_t *)((uint8_t *)obj + 0x110) = retain ? saved : ahalle::descriptor(peer);
    }
    return result;
}
extern "C" void *ahalle_factory(int index, int priority) {
    if (index == ahalle::ll::kPrivateIndex)
        return ahalle::ll::factory(priority);
    if (index != ahalle::kPrivateAdaptive)
        return tramp_factory(index, priority);
    {
        char text[128];
        auto prop = (int (*)(const char *, char *, const char *))(base() + ahalle_table.property_get);
        prop("bluetooth.a2dp.source.aptx_adaptive_priority.config", text, "6001");
        unsigned v = 0;
        for (unsigned i = 0; text[i]; i++) {
            if (i >= 6 || text[i] < '0' || text[i] > '9')
                return nullptr;
            v = v * 10 + (text[i] - '0');
        }
        priority = (int)v;
    }
    auto allocate = (void *(*)(size_t))(base() + ahalle_table.operator_new);
    void *obj = allocate(0x1e0);
    if (!obj)
        return nullptr;
    ((void (*)(void *, int))(base() + ahalle_table.aptx_hd_ctor))(obj, priority);
    while (__atomic_test_and_set(&vlock, __ATOMIC_ACQUIRE)) {
    }
    if (!adaptive_vtable[2]) {
        auto *old = *(uintptr_t **)obj;
        for (int i = -2; i < 11; i++)
            adaptive_vtable[i + 2] = old[i];
        adaptive_vtable[7] = (uintptr_t)&ahalle_adaptive_set;
        adaptive_vtable[10] = (uintptr_t)&ahalle_adaptive_peer;
    }
    __atomic_clear(&vlock, __ATOMIC_RELEASE);
    *(uintptr_t **)obj = adaptive_vtable + 2;
    fix(obj);
    return obj;
}
extern "C" bool ahalle_supported_ss(int index) {
    return index == ahalle::ll::kPrivateIndex || index == ahalle::kPrivateAdaptive
               ? true
               : tramp_supported_ss(index);
}
extern "C" int ahalle_source_index(const uint8_t *c) {
    return ahalle::ll::proxy(c)     ? ahalle::ll::kPrivateIndex
           : ahalle::proxy_codec(c) ? ahalle::kPrivateAdaptive
                                 : tramp_source_index(c);
}
extern "C" uint64_t ahalle_provider_index(const uint8_t *c) {
    return ahalle::ll::proxy(c) || ahalle::proxy_codec(c) ? 0 : tramp_provider_index(c);
}
extern "C" int ahalle_vendor_source_index(const uint8_t *c) {
    return ahalle::ll::proxy(c)     ? ahalle::ll::kPrivateIndex
           : ahalle::proxy_codec(c) ? ahalle::kPrivateAdaptive
                                 : tramp_vendor_source_index(c);
}
extern "C" bool ahalle_init_codec(int index, void *cfg) {
    if (index == ahalle::ll::kPrivateIndex) {
        uint8_t local[20] = {13, 0, 255, 0xd7, 0, 0, 0, 0x24, 0, 0x32, 0xa5, 0x4c, 255, 0};
        memcpy(cfg, local, 20);
        return true;
    }
    bool result = tramp_init_codec(index == ahalle::kPrivateAdaptive ? 3 : index, cfg);
    if (result && index == ahalle::kPrivateAdaptive)
        ahalle::mark_proxy((uint8_t *)cfg);
    return result;
}
#endif
#ifndef AHALLE_HAL_ONLY
extern "C" bool tramp_type_eq(const uint8_t *, const uint8_t *);
extern "C" bool tramp_equal(const uint8_t *, const uint8_t *);
extern "C" bool tramp_vendor_type_eq(const uint8_t *, const uint8_t *);
extern "C" bool tramp_hd_type_eq(const uint8_t *, const uint8_t *);
extern "C" bool tramp_hd_equal(const uint8_t *, const uint8_t *);
static bool private_equal(const uint8_t *a, const uint8_t *b) {
    for (unsigned i = 0; i < 14; i++)
        if (a[i] != b[i])
            return false;
    return true;
}
#define TYPE_WRAPPER(name)                                                                         \
    extern "C" bool ahalle_##name(const uint8_t *a, const uint8_t *b) {                               \
        bool aa = ahalle::proxy_codec(a), bb = ahalle::proxy_codec(b);                                   \
        bool al = ahalle::ll::proxy(a), bl = ahalle::ll::proxy(b);                                       \
        return aa || bb || al || bl ? (aa && bb) || (al && bl) : tramp_##name(a, b);               \
    }
#define VALUE_WRAPPER(name)                                                                        \
    extern "C" bool ahalle_##name(const uint8_t *a, const uint8_t *b) {                               \
        bool aa = ahalle::proxy_codec(a), bb = ahalle::proxy_codec(b);                                   \
        bool al = ahalle::ll::proxy(a), bl = ahalle::ll::proxy(b);                                       \
        return aa || bb || al || bl ? ((aa && bb) || (al && bl)) && private_equal(a, b)            \
                                    : tramp_##name(a, b);                                          \
    }
TYPE_WRAPPER(type_eq)
TYPE_WRAPPER(vendor_type_eq)
TYPE_WRAPPER(hd_type_eq)
VALUE_WRAPPER(equal)
VALUE_WRAPPER(hd_equal)
#endif
