// SPDX-License-Identifier: GPL-2.0-only
// Firmware-specific constants the payload reads at run time. The payload code holds no stock
// address of its own: a finalizer (tools/ahalle today, a phone-side tool later) writes this
// table, and the compile-time values in table.cpp are only its initial contents.
#pragma once
#include <stddef.h>
#include <stdint.h>

namespace ahalle {
struct Table {
    char magic[8];  // "AHALLETB"
    uint64_t operator_new, aptx_ctor, aptx_hd_ctor, aptx_hd_set_config, aptx_hd_set_peer_caps,
        property_get, peer_find, peer_cache, alarm_new, alarm_set, free_got, ui_meta, ui_vector,
        bta_av_co, active_peer_codec, malloc_got;
    uint32_t hal_type;  // HAL CodecConfiguration.codecType for aptX Adaptive (9 Samsung SEH, 8 AOSP)
    uint32_t aosp;      // 1: the AOSP audio-session HAL path is hooked
};
static_assert(sizeof(Table) == 8 + 16 * 8 + 8, "Table layout is shared with the finalizer");
}  // namespace ahalle

extern "C" __attribute__((visibility("hidden"))) const ahalle::Table ahalle_table;
