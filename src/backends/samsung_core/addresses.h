// SPDX-License-Identifier: GPL-2.0-only
// Stock libbluetooth_jni.so virtual addresses called or read by the payload.
// Defaults are the reference firmware's values. Other profiles pass -DAHALLE_ADDR_* from
// their verified table in tools/ahalle/backends/samsung_core.py; never edit
// these defaults to retarget a build.
#pragma once

#ifndef AHALLE_ADDR_OPERATOR_NEW
#define AHALLE_ADDR_OPERATOR_NEW 0xe62580  // operator new(size_t)
#endif
#ifndef AHALLE_ADDR_APTX_CTOR
#define AHALLE_ADDR_APTX_CTOR 0x972f58  // A2dpCodecConfigAptx::A2dpCodecConfigAptx(priority)
#endif
#ifndef AHALLE_ADDR_APTX_HD_CTOR
#define AHALLE_ADDR_APTX_HD_CTOR 0x9771c0  // A2dpCodecConfigAptxHd::A2dpCodecConfigAptxHd(priority)
#endif
#ifndef AHALLE_ADDR_APTX_HD_SET_CONFIG
#define AHALLE_ADDR_APTX_HD_SET_CONFIG 0x977290  // A2dpCodecConfigAptxHd::setCodecConfig
#endif
#ifndef AHALLE_ADDR_APTX_HD_SET_PEER_CAPS
#define AHALLE_ADDR_APTX_HD_SET_PEER_CAPS 0x9777b4  // A2dpCodecConfigAptxHd::setPeerCodecCapabilities
#endif
#ifndef AHALLE_ADDR_PROPERTY_GET
#define AHALLE_ADDR_PROPERTY_GET 0xdf4e84  // osi_property_get
#endif
#ifndef AHALLE_ADDR_PEER_FIND
#define AHALLE_ADDR_PEER_FIND 0x654d68  // BtaAvCoPeerCache::FindPeer
#endif
#ifndef AHALLE_ADDR_PEER_CACHE
#define AHALLE_ADDR_PEER_CACHE 0xf14368  // BtaAvCoPeerCache instance pointer (.bss)
#endif
#ifndef AHALLE_ADDR_ALARM_NEW
#define AHALLE_ADDR_ALARM_NEW 0xdee85c  // alarm_new_internal
#endif
#ifndef AHALLE_ADDR_ALARM_SET
#define AHALLE_ADDR_ALARM_SET 0xdef42c  // alarm_set_internal
#endif
#ifndef AHALLE_ADDR_FREE_GOT
#define AHALLE_ADDR_FREE_GOT 0xea6568  // free GOT slot
#endif
#ifndef AHALLE_ADDR_UI_META
#define AHALLE_ADDR_UI_META 0xeae890  // codec metadata (.bss)
#endif
#ifndef AHALLE_ADDR_UI_VECTOR
#define AHALLE_ADDR_UI_VECTOR 0xeae6c0  // supported codec vector (.bss)
#endif

// HAL CodecConfiguration.codecType for aptX Adaptive: Samsung SEH AIDL uses 9,
// AOSP android.hardware.bluetooth.audio uses 8 (6 is LC3, 7 VENDOR, 9 OPUS).
#ifndef AHALLE_HAL_ADAPTIVE_TYPE
#define AHALLE_HAL_ADAPTIVE_TYPE 9
#endif

// AHALLE_AOSP_HAL selects the AOSP audio-session path (getHalCodecConfiguration hook)
// instead of the Samsung seh_aidl converter hooks; it needs these two as well.
// Ported from lukemarshburn/Shizuka (GPL-2.0); see NOTICE. Not run on a device yet.
#ifdef AHALLE_AOSP_HAL
#if !defined(AHALLE_ADDR_BTA_AV_CO) || !defined(AHALLE_ADDR_ACTIVE_PEER_CODEC)
#error "AHALLE_AOSP_HAL requires AHALLE_ADDR_BTA_AV_CO and AHALLE_ADDR_ACTIVE_PEER_CODEC"
#endif
#endif
