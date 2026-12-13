// SPDX-License-Identifier: GPL-2.0-only
// Copyright (C) 2026 EomukP (AHALLE)
package io.github.eomukp.ahalle;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

/**
 * Looks for a newer release of AHALLE on GitHub. Off by default: it is the only thing in the app that uses
 * the network, and GitHub can see the phone's IP address. It never downloads or installs anything.
 */
final class UpdateCheck {
    static final String LATEST = "https://api.github.com/repos/EomukP/AHALLE/releases/latest";
    private static final String PAGE_PREFIX = "https://github.com/EomukP/AHALLE/";
    private static final long INTERVAL = 24L * 60 * 60 * 1000;
    private static final int LIMIT = 64 * 1024;
    private UpdateCheck() { }

    private static SharedPreferences prefs(Context context) { return CodecMemory.prefs(context); }
    static boolean enabled(Context context) { return prefs(context).getBoolean("update_check", false); }
    static void enable(Context context, boolean on) {
        SharedPreferences.Editor edit = prefs(context).edit().putBoolean("update_check", on);
        if (!on) edit.remove("update_version").remove("update_url").remove("update_at");
        edit.apply();
    }
    /** True when the automatic check is on and the last one is more than a day old. */
    static boolean due(Context context) {
        return enabled(context) && System.currentTimeMillis() - prefs(context).getLong("update_at", 0) > INTERVAL;
    }
    /** The newer version found by the last check, or null. */
    static String newerVersion(Context context, String current) {
        String version = prefs(context).getString("update_version", null);
        return version != null && newer(version, current) ? version : null;
    }
    static String pageUrl(Context context) { return prefs(context).getString("update_url", null); }

    /** Blocking network call: run it off the main thread. Returns false when the check could not be done. */
    static boolean run(Context context) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(LATEST).openConnection();
            connection.setConnectTimeout(8000); connection.setReadTimeout(8000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "AHALLE");
            if (connection.getResponseCode() != 200) return false;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[4096]; int count;
                while ((count = in.read(buffer)) > 0) { bytes.write(buffer, 0, count); if (bytes.size() > LIMIT) return false; }
            }
            JSONObject release = new JSONObject(bytes.toString("UTF-8"));
            String tag = release.optString("tag_name", ""), url = release.optString("html_url", "");
            String version = tag.startsWith("v") ? tag.substring(1) : tag;
            if (!version.matches("\\d+(\\.\\d+){0,3}") || !url.startsWith(PAGE_PREFIX)) return false;
            prefs(context).edit().putString("update_version", version).putString("update_url", url)
                .putLong("update_at", System.currentTimeMillis()).apply();
            return true;
        } catch (Exception failed) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Dotted numeric comparison: "1.0.1" is newer than "1.0.0" and than "1.0". */
    static boolean newer(String candidate, String current) {
        if (candidate == null || current == null || !candidate.matches("\\d+(\\.\\d+){0,3}") || !current.matches("\\d+(\\.\\d+){0,3}")) return false;
        String[] a = candidate.split("\\."), b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            long x = i < a.length ? Long.parseLong(a[i]) : 0, y = i < b.length ? Long.parseLong(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }
}
