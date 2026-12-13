// SPDX-License-Identifier: GPL-2.0-only
/** Private codec IDs and mode words are meaningful only for their verified backend. */
final class CodecPresentation {
    // Profiles that use the Samsung native backend and its private codec slots: the profile the
    // phone generates at install ("generated", built from the seh or aosp template), the two
    // templates themselves, and ported profiles, which tools/port_firmware.py names
    // samsung-<model>-<build>.
    static final String SAMSUNG_F966N = "seh";

    static boolean samsungFamily(String profile) {
        return profile != null && (profile.equals("generated") || profile.equals("seh") || profile.equals("aosp") || profile.startsWith("samsung-sm-"));
    }

    static boolean losslessSelection(String profile, boolean le, int type) {
        return !le && samsungFamily(profile) && type == 12;
    }

    static String name(String profile, boolean le, int type, String systemName) {
        if (losslessSelection(profile, le, type)) return "aptX Lossless (selection)";
        if (!le && samsungFamily(profile) && type == 13) return "aptX LL";
        return systemName == null || systemName.trim().isEmpty() ? "Codec " + type : systemName;
    }

    static String mode(String profile, int type, long value) {
        if (!samsungFamily(profile)) return null;
        if (type == 12) return "Lossless request";
        if (type != 7) return null;
        if (value == 4096) return "HQ";
        if (value == 8192) return "Low latency";
        return value == 0 ? "Default" : null;
    }
}
