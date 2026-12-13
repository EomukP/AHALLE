# What AHALLE changes

AHALLE changes three things. Everything is applied as patched copies bind-mounted over the
stock files, so nothing is written to the system partitions.

## 1. Native library (`libbluetooth_jni.so`)

The finalizer installs 25 hooks (Samsung SEH firmware; the AOSP recipe uses its own set).
They do these jobs:

- **aptX Adaptive.** The stock stack already has an aptX HD path ("Samsung HD internal
  proxy"). AHALLE reuses it as a proxy for aptX Adaptive (public codec type 7, R2.2 feature
  set). The converter result of the stock aptX HD path is rewritten into the Adaptive
  selection; the proxy is never sent to the headset or the HAL.
- **aptX LL.** Low latency is an encoder-mode switch (HQ or LL) on the Qualcomm controller
  protocol, with strict checks of the headset's capabilities.
- **aptX Lossless.** "Lossless" is a selection in the codec list (type 12). It is never
  written to AVDTP or the HAL. The audio container passed down stays PCM24.
- **Peer negotiation.** The headset's capabilities are validated before anything is
  selected. Unknown or malformed input is rejected, and a forged proxy marker is refused.

## 2. Audio HAL library

One hook, on `IsOffloadCodecConfigurationValid` (the check of an offload codec
configuration) in the Samsung vendor codec code. The conversion of the codec configuration
for the HAL is done in the native library by the `A2dpAptxToHalConfig` hook. Samsung firmware
uses `libsehbluetooth_audio_session_aidl.so`, AOSP-style firmware uses
`libbluetooth_audio_session_aidl.so`; the module detects which one is registered.

### The 25 native hooks

| Area | Hooked stock functions |
|---|---|
| Codec comparison | `A2DP_CodecEquals`, `A2DP_CodecTypeEquals`, `A2DP_VendorCodecEqualsAptxHd`, `A2DP_VendorCodecTypeEqualsAptxHd`, `A2DP_VendorCodecTypeEquals` |
| Codec index and SEP lookup | `A2DP_SourceCodecIndex`, `A2DP_VendorSourceCodecIndex`, `source_codec_index`, `bta_av_co_get_sep_info_idx` |
| Codec creation and support | `A2dpCodecConfig::createCodec`, `A2dpCodecs::isSupportedCodecSs`, `getSupportedCodecTypesNative`, `newBluetoothCodecType`, `prepareCodecPreferences`, `setCodecUserConfig`, `getCodecSpecificConfig` |
| AVDTP configuration | `avdt_msg_bld_cfg`, `avdt_msg_prs_cfg`, `avdt_msg_send`, `A2DP_InitCodecConfig` |
| Controller | `BTM_VendorSpecificCommand`, `BtaAvCo::UpdateAllSelectableSourceCodecs` |
| Hand-over to the HAL | `A2dpAptxToHalConfig`, `IsCodecOffloadingEnabled`, `bta2dp_audio_config_callback` |

The areas are grouped by the name of each function.

## 3. Bluetooth app (`Bluetooth.apk`, 6 smali files)

| File | Change |
|---|---|
| `A2dpCodecConfig` | Accepts codec types 7 (Adaptive) and 12 (Lossless) |
| `AdapterService` | Decides when a Classic audio profile is required for dual-mode devices; completes pending preferred-profile requests |
| `LeAudioService` | Prepares the LE to Classic handoff |
| `ActiveDeviceManager` | Two null guards |
| `A2dpService` | Reads the codec status for the HQ path |
| `Utils$DualModeAudioSetting` | Turns one flag on |

Each patched file is checked against the SHA-256 recorded in the recipe before and after.
