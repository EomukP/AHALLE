// SPDX-License-Identifier: GPL-2.0-only
// Copyright (C) 2026 EomukP (AHALLE)
package io.github.eomukp.ahalle;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/** The last codec the user picked in the app, kept per headset address. */
final class CodecMemory {
    private static final String ADDRESS = "(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}";
    private CodecMemory() { }

    static SharedPreferences prefs(Context context) { return context.getSharedPreferences("codec_memory", Context.MODE_PRIVATE); }
    static boolean enabled(Context context) { return prefs(context).getBoolean("enabled", true); }
    static void enable(Context context, boolean on) { prefs(context).edit().putBoolean("enabled", on).apply(); }

    static void save(Context context, String address, String family, String mode, int rate, int bits) {
        if (address == null || !address.matches(ADDRESS) || family == null || mode == null) return;
        try {
            JSONObject value = new JSONObject().put("family", family).put("mode", mode).put("rate", rate).put("bits", bits);
            prefs(context).edit().putString("dev." + address.toUpperCase(java.util.Locale.ROOT), value.toString()).apply();
        } catch (Exception ignored) { }
    }
    static JSONObject load(Context context, String address) {
        if (address == null || !address.matches(ADDRESS)) return null;
        try {
            String text = prefs(context).getString("dev." + address.toUpperCase(java.util.Locale.ROOT), null);
            return text == null ? null : new JSONObject(text);
        } catch (Exception broken) { return null; }
    }
    static void forget(Context context, String address) {
        if (address != null && address.matches(ADDRESS))
            prefs(context).edit().remove("dev." + address.toUpperCase(java.util.Locale.ROOT)).apply();
    }

    private static int first(JSONArray values) { return values == null || values.length() == 0 ? -1 : values.optInt(0, -1); }
    /** True when the codec the stack reports is exactly this choice. */
    static boolean seen(JSONObject observed, String family, String mode, int rate, int bits) {
        return observed != null && family.equals(observed.optString("family"))
            && first(observed.optJSONArray("sample_rates_hz")) == rate && first(observed.optJSONArray("bit_depths")) == bits
            && (mode.equals("default") || mode.equals(observed.optString("mode")));
    }
    /** True when the connected headset still offers this codec at this rate and depth. */
    static boolean supports(JSONObject playback, String family, int rate, int bits) {
        JSONArray list = playback == null ? null : playback.optJSONArray("selectable");
        if (list != null) for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null || !family.equals(item.optString("family")) || item.optJSONArray("modes") == null || item.optJSONArray("modes").length() == 0) continue;
            if (contains(item.optJSONArray("sample_rates_hz"), rate) && contains(item.optJSONArray("bit_depths"), bits)) return true;
        }
        return false;
    }
    private static boolean contains(JSONArray values, int wanted) {
        if (values != null) for (int i = 0; i < values.length(); i++) if (values.optInt(i, -1) == wanted) return true;
        return false;
    }
}
