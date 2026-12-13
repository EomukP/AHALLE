// SPDX-License-Identifier: GPL-2.0-only
// Copyright (C) 2026 EomukP (AHALLE)
package io.github.eomukp.ahalle;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Looks for a newer release of AHALLE on GitHub. Off by default: it is the only thing in the app that uses
 * the network, and GitHub can see the phone's IP address. It never downloads or installs anything.
 * Two channels: stable (final releases only) and beta (final releases and pre-releases such as 1.1.0-beta.1).
 */
final class UpdateCheck {
    static final String RELEASES = "https://api.github.com/repos/EomukP/AHALLE/releases?per_page=10";
    private static final String PAGE_PREFIX = "https://github.com/EomukP/AHALLE/";
    private static final long INTERVAL = 24L * 60 * 60 * 1000;
    private static final int LIMIT = 256 * 1024;
    /** Semantic version: 1.2, 1.2.3 or 1.2.3.4, optionally followed by -beta.1 style pre-release identifiers. */
    private static final Pattern VERSION = Pattern.compile("(\\d+(?:\\.\\d+){0,3})(?:-([0-9A-Za-z]+(?:\\.[0-9A-Za-z]+)*))?");
    private UpdateCheck() { }

    private static SharedPreferences prefs(Context context) { return CodecMemory.prefs(context); }
    static boolean enabled(Context context) { return prefs(context).getBoolean("update_check", false); }
    static void enable(Context context, boolean on) {
        SharedPreferences.Editor edit = prefs(context).edit().putBoolean("update_check", on);
        if (!on) forget(edit);
        edit.apply();
    }
    private static void forget(SharedPreferences.Editor edit) { edit.remove("update_version").remove("update_url").remove("update_at"); }
    static boolean beta(Context context) { return "beta".equals(prefs(context).getString("update_channel", "stable")); }
    /** Switching channel drops the saved answer: it belongs to the other channel. */
    static void channel(Context context, boolean beta) {
        SharedPreferences.Editor edit = prefs(context).edit().putString("update_channel", beta ? "beta" : "stable");
        forget(edit);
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
            connection = (HttpURLConnection) new URL(RELEASES).openConnection();
            connection.setConnectTimeout(8000); connection.setReadTimeout(8000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "AHALLE");
            if (connection.getResponseCode() != 200) return false;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[4096]; int count;
                while ((count = in.read(buffer)) > 0) { bytes.write(buffer, 0, count); if (bytes.size() > LIMIT) return false; }
            }
            String[] best = pick(new JSONArray(bytes.toString("UTF-8")), beta(context));
            SharedPreferences.Editor edit = prefs(context).edit().putLong("update_at", System.currentTimeMillis());
            if (best == null) edit.remove("update_version").remove("update_url");
            else edit.putString("update_version", best[0]).putString("update_url", best[1]);
            edit.apply();
            return true;
        } catch (Exception failed) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /**
     * The highest version the channel may see, as {version, page}, or null. Drafts never count. A release
     * is a pre-release when GitHub marks it so or its tag has a "-..." part; stable never sees those.
     */
    static String[] pick(JSONArray releases, boolean beta) {
        String[] best = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.optJSONObject(i);
            if (release == null || release.optBoolean("draft", false)) continue;
            String tag = release.optString("tag_name", ""), url = release.optString("html_url", "");
            String version = tag.startsWith("v") ? tag.substring(1) : tag;
            Matcher match = VERSION.matcher(version);
            if (!match.matches() || !url.startsWith(PAGE_PREFIX)) continue;
            boolean pre = release.optBoolean("prerelease", false) || match.group(2) != null;
            if (pre && !beta) continue;
            if (best == null || newer(version, best[0])) best = new String[] { version, url };
        }
        return best;
    }

    /** Semantic Versioning order: the number first; a pre-release is lower than the same number without one. */
    static boolean newer(String candidate, String current) {
        if (candidate == null || current == null) return false;
        Matcher a = VERSION.matcher(candidate), b = VERSION.matcher(current);
        if (!a.matches() || !b.matches()) return false;
        String[] x = a.group(1).split("\\."), y = b.group(1).split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length ? Long.parseLong(x[i]) : 0, q = i < y.length ? Long.parseLong(y[i]) : 0;
            if (p != q) return p > q;
        }
        String pa = a.group(2), pb = b.group(2);
        if (pa == null || pb == null) return pa == null && pb != null;
        String[] u = pa.split("\\."), v = pb.split("\\.");
        for (int i = 0; i < Math.min(u.length, v.length); i++) {
            boolean un = u[i].matches("\\d+"), vn = v[i].matches("\\d+");
            int order;
            if (un && vn) order = Long.compare(Long.parseLong(u[i]), Long.parseLong(v[i]));
            else if (un != vn) order = un ? -1 : 1; // numbers rank below words
            else order = u[i].compareTo(v[i]);
            if (order != 0) return order > 0;
        }
        return u.length > v.length;
    }
}
