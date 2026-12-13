// SPDX-License-Identifier: GPL-2.0-only
// Copyright (C) 2026 EomukP (AHALLE)
package io.github.eomukp.ahalle;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONObject;

/**
 * When a headset connects, selects the codec the user last chose for it. Android always starts a new
 * connection from its own codec priority, so the app asks the module bridge to switch once the link is stable.
 */
public final class ConnectReceiver extends BroadcastReceiver {
    private static final Set<String> RUNNING = new HashSet<>();

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) return;
        if (!CodecMemory.enabled(context)) return;
        BluetoothDevice device = Build.VERSION.SDK_INT >= 33
            ? intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class)
            : intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (device == null) return;
        final String address = device.getAddress();
        final JSONObject saved = CodecMemory.load(context, address);
        if (saved == null) return;
        synchronized (RUNNING) { if (!RUNNING.add(address)) return; }
        final Context app = context.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try { note(app, "connected " + address); restore(app, address, saved); }
            catch (Exception error) { note(app, "failed: " + error); }
            finally { synchronized (RUNNING) { RUNNING.remove(address); } pending.finish(); }
        }, "codec-restore").start();
    }

    private static void note(Context app, String text) {
        try (java.io.FileWriter out = new java.io.FileWriter(new File(app.getFilesDir(), "restore.log"), true)) {
            out.write(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date()) + " " + text + "\n");
        } catch (Exception ignored) { }
    }
    private static void pause(long millis) throws InterruptedException { Thread.sleep(millis); }

    private static void restore(Context app, String address, JSONObject saved) throws Exception {
        final String family = saved.optString("family"), mode = saved.optString("mode");
        final int rate = saved.optInt("rate", -1), bits = saved.optInt("bits", -1);
        if (family.isEmpty() || mode.isEmpty() || rate < 0 || bits < 0) return;
        RootApi api = new RootApi();
        // After a reboot the headset can connect a moment before the module opens its bridge:
        // wait for the bridge instead of giving up.
        final long bridgeEnd = SystemClock.elapsedRealtime() + 30_000;
        while (!api.usePublished(new File(app.getFilesDir(), "bridge-socket"))) {
            if (SystemClock.elapsedRealtime() >= bridgeEnd) { note(app, "bridge not reachable"); return; }
            pause(3000);
        }
        final long end = SystemClock.elapsedRealtime() + 45_000;
        String last = null;
        int stable = 0, missing = 0;
        pause(4000); // The audio link comes up a moment after the radio link.
        while (SystemClock.elapsedRealtime() < end) {
            JSONObject state;
            try { state = api.json("playback", 20, "get", "active"); }
            catch (Exception busy) { note(app, "get: " + busy.getMessage()); pause(3000); continue; }
            JSONObject device = state.optJSONObject("device"), seen = state.optJSONObject("observed");
            if (device == null || !address.equalsIgnoreCase(device.optString("address")) || !device.optBoolean("connected")
                || seen == null || !seen.optBoolean("available")) { stable = 0; pause(3000); continue; }
            note(app, "seen " + seen.optString("family") + " " + seen.optJSONArray("sample_rates_hz"));
            if (CodecMemory.seen(seen, family, mode, rate, bits)) { note(app, "already selected"); return; }
            String key = seen.optString("family") + seen.optString("mode") + seen.optJSONArray("sample_rates_hz") + seen.optJSONArray("bit_depths");
            stable = key.equals(last) ? stable + 1 : 1;
            last = key;
            if (stable >= 2) { // Same codec twice in a row: the connection has settled.
                if (!CodecMemory.supports(state, family, rate, bits)) {
                    // Right after connecting, the headset's codec list is still changing: look again a few times.
                    if (++missing <= 3) { note(app, family + " not offered yet, looking again"); pause(4000); continue; }
                    // The remembered codec is kept: the headset may simply be connected in another mode right now.
                    note(app, "headset no longer offers " + family + "; kept the remembered codec");
                    return;
                }
                note(app, "selecting " + family);
                api.json("playback", 25, "select", "active", family, mode, Integer.toString(rate), Integer.toString(bits));
                note(app, "selected");
                return;
            }
            pause(3000);
        }
    }
}
