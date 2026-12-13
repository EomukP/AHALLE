// SPDX-License-Identifier: GPL-2.0-only
// Copyright (C) EmilyTsum (original Shizuka settings app)
// Copyright (C) 2026 EomukP (AHALLE modifications)
package io.github.eomukp.ahalle;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** AHALLE: choose aptX HD, Adaptive, LL and Lossless, and manage the module, over the module's shared APIs. */
public final class MainActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private final RootApi api = new RootApi();
    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private JSONObject snapshot = new JSONObject();
    private volatile JSONObject pendingPlayback, pendingSnapshot;
    private JSONObject playback = new JSONObject();
    private JSONObject compat = new JSONObject();
    private String moduleStatus = "";
    private long connectStart;
    private String page = "home", error, errorKind, notice, noticeKind = "", switchTarget;
    private boolean refreshing, working, resumed;
    private long updatedAt, playbackAt;
    private String playbackKey = "";
    private TextView titleView, backButton, tagline;
    private ScrollView scroll;
    private LinearLayout body;
    private interface Work { String run() throws Exception; }
    // A headset connected, disconnected or changed state: read the module and the codec list again now,
    // and twice more while the connection settles (the headset's codec list changes for a while).
    private boolean forcePlayback;
    private final Runnable kickNow = new Runnable() { @Override public void run() {
        if (!resumed || isDestroyed()) return;
        if (error != null) return;
        if (refreshing) { ui.postDelayed(this, 500); return; }
        forcePlayback = true; refresh(false);
    } };
    private final android.content.BroadcastReceiver btWatch = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            ui.removeCallbacks(kickNow);
            ui.postDelayed(kickNow, 300); ui.postDelayed(kickNow, 3500); ui.postDelayed(kickNow, 9000);
        }
    };
    private boolean btWatching;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            if (error == null) refresh(false); // After a failure only an explicit retry asks for root again.
            ui.postDelayed(this, 4000);
        }
    };

    // ---- lifecycle ---------------------------------------------------------------------------

    @Override public void onCreate(Bundle saved) {
        T.use(CodecMemory.prefs(this).getString("lang", ""));
        super.onCreate(saved);
        api.bind(socketExtra(getIntent()));
        if (saved != null) page = saved.getString("page", "home");
        LinearLayout root = Ui.column(this);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout header = Ui.row(this);
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 6));
        backButton = Ui.text(this, "‹", 30, primary(), false);
        backButton.setGravity(Gravity.CENTER);
        Ui.tap(backButton, () -> show("home"));
        header.addView(backButton, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 44)));
        titleView = Ui.text(this, "AHALLE", 26, primary(), true);
        header.addView(titleView, new LinearLayout.LayoutParams(WRAP, WRAP));
        // The full name, small, next to the short one; only on the home screen.
        String full = "aptX HD \u00b7 Adaptive \u00b7 LL \u00b7 Lossless Enabler";
        android.text.SpannableString styled = new android.text.SpannableString(full);
        int[] marks = { full.indexOf("aptX"), full.indexOf("HD"), full.indexOf("Adaptive"), full.indexOf("LL"), full.indexOf("Lossless"), full.indexOf("Enabler") };
        for (int mark : marks) {
            styled.setSpan(new android.text.style.ForegroundColorSpan(Ui.dark(this) ? 0xFF5EEAD4 : 0xFF0F766E), mark, mark + 1, 0);
            styled.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), mark, mark + 1, 0);
        }
        tagline = Ui.text(this, "", 10, secondary(), false);
        tagline.setText(styled);
        // Two lines at most: on a narrow screen or with a large font the name wraps instead of being cut off.
        tagline.setMaxLines(2);
        tagline.setAutoSizeTextTypeUniformWithConfiguration(6, 10, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        tagline.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), 0, 0);
        header.addView(tagline, new LinearLayout.LayoutParams(0, WRAP, 1f));
        root.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        body = Ui.column(this);
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 24));
        scroll.addView(body, new ViewGroup.LayoutParams(MATCH, WRAP));
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        setContentView(root);
        root.requestApplyInsets();
        render();
        refresh(true);
    }
    private static String socketExtra(Intent intent) { return intent.getStringExtra("ahalle_socket"); }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent);
        String socket = socketExtra(intent);
        if (socket != null) api.bind(socket);
        error = null; errorKind = null; notice = null; refreshing = false;
        snapshot = new JSONObject(); playback = new JSONObject();
        updatedAt = 0; render(); refresh(true);
    }
    /** The app theme chosen in Settings (Light / Dark) overrides the phone's mode for this app only. */
    @Override protected void attachBaseContext(Context base) {
        String theme = CodecMemory.prefs(base).getString("theme", "");
        if (theme.equals("light") || theme.equals("dark")) {
            android.content.res.Configuration config = new android.content.res.Configuration(base.getResources().getConfiguration());
            config.uiMode = (config.uiMode & ~0x30) | (theme.equals("dark") ? 0x20 : 0x10);
            base = base.createConfigurationContext(config);
        }
        super.attachBaseContext(base);
    }
    @Override protected void onResume() {
        super.onResume(); resumed = true; ui.postDelayed(poll, 4000);
        autoCheckUpdate();
        if (!btWatching) {
            android.content.IntentFilter filter = new android.content.IntentFilter();
            filter.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED);
            filter.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED);
            filter.addAction(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
            filter.addAction(android.bluetooth.BluetoothA2dp.ACTION_PLAYING_STATE_CHANGED);
            try { registerReceiver(btWatch, filter); btWatching = true; } catch (RuntimeException ignored) { }
        }
        // Asked once: Android 12+ only delivers the headset-connected signal to apps allowed "nearby devices".
        if (needsNearbyPermission() && !CodecMemory.prefs(this).getBoolean("asked", false)) { CodecMemory.prefs(this).edit().putBoolean("asked", true).apply(); askNearbyPermission(); }
    }
    private boolean needsNearbyPermission() {
        return Build.VERSION.SDK_INT >= 31 && CodecMemory.enabled(this)
            && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED;
    }
    private void askNearbyPermission() { requestPermissions(new String[] {android.Manifest.permission.BLUETOOTH_CONNECT}, 7); }
    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) { super.onRequestPermissionsResult(code, names, results); render(); }
    @Override protected void onPause() {
        resumed = false; ui.removeCallbacks(poll); ui.removeCallbacks(kickNow);
        if (btWatching) { try { unregisterReceiver(btWatch); } catch (RuntimeException ignored) { } btWatching = false; }
        super.onPause();
    }
    @Override protected void onDestroy() { ui.removeCallbacks(poll); hideBusy(); workers.shutdown(); super.onDestroy(); }
    @Override protected void onSaveInstanceState(Bundle out) { out.putString("page", page); super.onSaveInstanceState(out); }
    @Override public void onBackPressed() { if (!page.equals("home")) show("home"); else super.onBackPressed(); }

    private void show(String next) { page = next; notice = null; render(); scroll.scrollTo(0, 0); refresh(next.equals("module") || next.equals("home")); }

    // ---- data --------------------------------------------------------------------------------

    private void refresh(boolean full) {
        if (refreshing || isFinishing() || isDestroyed()) return;
        refreshing = true;
        if (!api.bound()) { connectStart = System.currentTimeMillis(); ui.postDelayed(() -> { if (refreshing && !isDestroyed()) render(); }, 3500); }
        final long[] requestGeneration = { api.generation() };
        final String[] playbackKeyNext = { null };
        workers.execute(() -> {
            JSONObject fresh = null, playing = null, comp = null;
            String failed = null, failedKind = null, modText = null;
            try {
                // Opened from the launcher: ask for root ourselves instead of needing KernelSU Action.
                if (!api.bound() && requestGeneration[0] == api.generation()) {
                    java.io.File published = new java.io.File(getFilesDir(), "bridge-socket");
                    api.publishedFile(published);
                    boolean ready = api.usePublished(published);
                    // Right after boot the module may still be setting up: give its bridge time before asking for su.
                    final boolean earlyBoot = android.os.SystemClock.elapsedRealtime() < 10 * 60 * 1000;
                    for (long end = System.currentTimeMillis() + 30000; !ready && earlyBoot && System.currentTimeMillis() < end; ) {
                        Thread.sleep(3000);
                        ready = api.usePublished(published);
                    }
                    if (!ready) {
                        try { api.startWithSu(android.os.Process.myUid()); }
                        catch (RootApi.Unavailable denied) {
                            if (earlyBoot) throw new RootApi.Unavailable("starting", "The module is still setting up after boot. Wait a minute and try again.");
                            throw denied;
                        }
                    }
                    requestGeneration[0] = api.generation();
                }
                fresh = api.json("status", 20);
                if (page.equals("module") || (full && page.equals("home")) || moduleState().equals("activating")) {
                    try { modText = api.call("control", 30, "status"); } catch (Exception e) { modText = clean(e); }
                    try { comp = api.json("compat", 20); } catch (Exception e) { comp = object("ok", true, "error", clean(e)); }
                }
                // The codec list follows the connection: read it again when the headset or codec changes,
                // and retry a failed read now and then (a headset that connected after launch).
                String key = keyOf(fresh);
                boolean ready = playback.optJSONObject("device") != null && playback.optJSONObject("device").optBoolean("connected");
                boolean changed = forcePlayback || !key.equals(playbackKey) || (!key.isEmpty() && !ready && System.currentTimeMillis() - playbackAt > 10000);
                if (page.equals("home") && (full || changed)) {
                    forcePlayback = false;
                    playbackKeyNext[0] = key;
                    try { playing = api.json("playback", 20, "get", "active"); }
                    catch (Exception e) { playing = object("available", false, "error", clean(e)); }
                }
            } catch (Exception e) { failed = clean(e); failedKind = e instanceof RootApi.Unavailable ? ((RootApi.Unavailable)e).kind : "connection"; }
            final JSONObject a = fresh, c = playing, k = comp;
            final String message = failed, kind = failedKind, m = modText;
            ui.post(() -> {
                if (isDestroyed() || requestGeneration[0] != api.generation()) return;
                refreshing = false; spinReload = false; error = message; errorKind = kind;
                if (message != null) {
                    // A dead session is dropped so the next retry starts a new root session.
                    if ("session".equals(kind) || "starting".equals(kind)) api.bind(null);
                    snapshot = new JSONObject(); playback = new JSONObject();
                    updatedAt = 0; page = "home";
                    render(); return;
                }
                if (a != null) { snapshot = a; updatedAt = System.currentTimeMillis(); }
                if (m != null) moduleStatus = m;
                if (k != null) compat = k;
                if (c != null) { playback = c; playbackAt = System.currentTimeMillis(); if (playbackKeyNext[0] != null) playbackKey = playbackKeyNext[0]; }
                render();
            });
        });
    }
    private AlertDialog busy;
    /** Blocking progress popup while a module action runs. */
    private void showBusy(String text) {
        LinearLayout box = Ui.row(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 22), Ui.dp(this, 24), Ui.dp(this, 22));
        box.addView(new android.widget.ProgressBar(this), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        TextView label = Ui.text(this, text, 16, primary(), false);
        label.setPadding(Ui.dp(this, 18), 0, 0, 0);
        box.addView(label);
        busy = new AlertDialog.Builder(this).setView(box).setCancelable(false).create();
        busy.show();
    }
    private void hideBusy() { if (busy != null) { try { busy.dismiss(); } catch (Exception ignored) { } busy = null; } }
    private void perform(String title, Work work) {
        if (working) { toast("Working…"); return; }
        working = true; notice = null; noticeKind = ""; render();
        if (switchTarget == null) showBusy(T.t(title) + "…");
        workers.execute(() -> {
            String message;
            try { message = work.run(); }
            catch (Exception e) { message = clean(e); }
            // After a codec switch, read the headline status too while the loading state is still shown.
            if (pendingPlayback != null) { try { pendingSnapshot = api.json("status", 20); } catch (Exception ignored) { } }
            final String result = message;
            ui.post(() -> {
                if (isDestroyed()) return;
                working = false; switchTarget = null; hideBusy();
                notice = null; noticeKind = "";
                if (result.startsWith("OK:")) toast(T.t(result).substring(3));
                else if (result.startsWith("+")) { /* the codec card shows the new state */ }
                else {
                    boolean switchFail = result.startsWith("!");
                    String text = tidy(switchFail ? result.substring(1) : result);
                    dialog(switchFail ? "Switch failed" : "Something went wrong", text);
                }
                JSONObject latest = pendingPlayback, latestStatus = pendingSnapshot; pendingPlayback = null; pendingSnapshot = null;
                if (latestStatus != null) { snapshot = latestStatus; updatedAt = System.currentTimeMillis(); }
                if (latest != null && latest.optJSONObject("observed") != null) { playback = latest; playbackAt = System.currentTimeMillis(); }
                render(); refresh(true);
            });
        });
    }
    /** Module scripts prefix their log lines with the original project name; users only need the message. */
    private static String tidy(String text) {
        String clean = text == null ? "" : text.replaceAll("(?im)^\\s*ahalle:\\s*", "").trim();
        if (clean.contains("did not inherit")) return "Bluetooth rejected it, so stock was restored. Retry; if it keeps failing, reboot.";
        if (clean.contains("audio HAL not recognized")) return "This device's Bluetooth audio HAL is not the one this build supports, so nothing was changed.";
        String[] lines = clean.split("\\n");
        return lines.length > 2 ? lines[0] + "\n" + lines[1] : clean;
    }
    private static String clean(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isEmpty()) message = e.getClass().getSimpleName();
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }
    private static JSONObject object(Object... pairs) {
        JSONObject out = new JSONObject();
        try { for (int i = 0; i < pairs.length; i += 2) out.put((String)pairs[i], pairs[i + 1]); } catch (Exception ignored) { }
        return out;
    }
    private static JSONArray array(JSONObject object, String key) {
        JSONArray value = object == null ? null : object.optJSONArray(key);
        return value == null ? new JSONArray() : value;
    }
    private static int first(JSONArray values, int fallback) { return values == null || values.length() == 0 ? fallback : values.optInt(0, fallback); }
    private static String pretty(JSONObject json) { try { return json.toString(2); } catch (Exception e) { return json.toString(); } }
    private void copy(String label, String text) {
        ((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(label, text));
        toast("Copied to clipboard");
    }
    private void toast(String text) { Toast.makeText(this, T.t(text), Toast.LENGTH_SHORT).show(); }
    /** Identity of the current connection and codec; a change means the codec list must be read again. */
    private static String keyOf(JSONObject snap) {
        JSONArray list = snap == null ? null : snap.optJSONArray("devices");
        JSONObject d = list == null || list.length() == 0 ? null : list.optJSONObject(0);
        if (d == null) return "";
        JSONObject c = d.optJSONObject("codec");
        return d.optString("device") + "|" + (c == null ? "" : c.optString("name") + c.optString("mode") + c.optJSONArray("sample_rates_hz") + c.optJSONArray("bit_depths"));
    }
    private JSONObject device() { JSONArray list = snapshot.optJSONArray("devices"); return list == null || list.length() == 0 ? new JSONObject() : list.optJSONObject(0); }
    private JSONObject codec() { JSONObject d = device(); JSONObject value = d == null ? null : d.optJSONObject("codec"); return value == null ? new JSONObject() : value; }
    private String connectionName() { JSONObject d = device(); return d == null ? "No active device" : d.optString("device", "No active device"); }
    private static String rateLabel(int rate) { return rate == 44100 ? "44.1 kHz" : (rate / 1000) + " kHz"; }
    private static String modeLabel(String mode) { return mode.equals("ll") ? T.t("Low latency") : mode.equals("hq") ? T.t("High quality") : ""; }
    private String specLine(JSONObject codec) {
        List<String> spec = new ArrayList<>();
        int rate = first(codec.optJSONArray("sample_rates_hz"), 0), bits = first(codec.optJSONArray("bit_depths"), 0);
        String mode = codec.optString("mode", "");
        if (rate > 0) spec.add(rateLabel(rate));
        if (bits > 0) spec.add(bits + " bit");
        if (mode.equals("hq") || mode.equals("ll")) spec.add(modeLabel(mode));
        return String.join(" · ", spec);
    }
    private void androidSettings() { startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); }
    private String moduleState() {
        String text = moduleStatus == null ? "" : moduleStatus;
        if (text.contains("unsupported firmware")) return "unsupported";
        if (text.contains("activating")) return "activating";
        if (text.contains("trial: watchdog armed")) return "trial";
        if (text.contains("active;")) return "kept";
        if (text.contains("inactive")) return "inactive";
        return "unknown";
    }
    private void openKernelSu() {
        for (String name : new String[] {"me.weishu.kernelsu", "com.rifsxd.ksunext"}) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(name);
            if (launch != null) { startActivity(launch); return; }
        }
        toast("Open KernelSU manually.");
    }
    /** The codec entry the connected peer can select, matched by Android's codec type. */
    private JSONObject peerCodec(int type) {
        JSONArray list = array(playback, "selectable");
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item != null && item.optInt("type", -2) == type) return item;
        }
        return null;
    }
    private static boolean canSelect(JSONObject peer) { return peer != null && array(peer, "modes").length() > 0; }

    // ---- dialogs -----------------------------------------------------------------------------

    private void dialog(String title, String text) {
        new AlertDialog.Builder(this).setTitle(T.t(title)).setMessage(T.t(text))
            .setPositiveButton(T.t("Done"), null).setNeutralButton(T.t("Copy"), (d, w) -> copy(title, text)).show();
    }
    private void confirm(String title, String text, String action, Runnable run) {
        new AlertDialog.Builder(this).setTitle(T.t(title)).setMessage(T.t(text)).setNegativeButton(T.t("Cancel"), null)
            .setPositiveButton(T.t(action), (d, w) -> run.run()).show();
    }
    private void choose(String title, List<String> labels, java.util.function.IntConsumer picked) {
        if (labels.isEmpty()) { toast("No options available."); return; }
        new AlertDialog.Builder(this).setTitle(T.t(title)).setItems(labels.toArray(new String[0]), (dialog, which) -> picked.accept(which))
            .setNegativeButton(T.t("Cancel"), null).show();
    }
    private static List<Integer> distinct(JSONArray values, boolean losslessOnly, int only) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) { int v = values.optInt(i); if ((!losslessOnly || v == only) && !out.contains(v)) out.add(v); }
        return out;
    }
    private int choiceCount(JSONObject peer) {
        boolean lossless = "lossless".equals(peer.optString("family"));
        return Math.max(1, array(peer, "modes").length()) * distinct(array(peer, "sample_rates_hz"), lossless, 44100).size()
            * distinct(array(peer, "bit_depths"), lossless, 16).size();
    }
    private void chooseCodec(JSONObject peer) {
        final String family = peer.optString("family"), name = peer.optString("name", "Codec");
        final boolean lossless = family.equals("lossless");
        JSONArray modes = array(peer, "modes");
        final List<String> modeList = new ArrayList<>();
        for (int m = 0; m < modes.length(); m++) modeList.add(modes.optString(m));
        final List<Integer> rateList = distinct(array(peer, "sample_rates_hz"), lossless, 44100), bitList = distinct(array(peer, "bit_depths"), lossless, 16);
        if (modeList.isEmpty() || rateList.isEmpty() || bitList.isEmpty()) { toast("No options available."); return; }
        // Only one possible choice: nothing to ask, switch right away.
        if (modeList.size() * rateList.size() * bitList.size() == 1) { applyCodec(name, family, modeList.get(0), rateList.get(0), bitList.get(0)); return; }
        // Start from what is playing when this is the codec in use, otherwise from the best quality.
        JSONObject seen = playback.optJSONObject("observed");
        int startRate = Collections.max(rateList), startBits = Collections.max(bitList);
        if (seen != null && family.equals(seen.optString("family"))) {
            int r = first(seen.optJSONArray("sample_rates_hz"), -1), b = first(seen.optJSONArray("bit_depths"), -1);
            if (rateList.contains(r)) startRate = r;
            if (bitList.contains(b)) startBits = b;
        }
        final boolean playingThis = seen != null && family.equals(seen.optString("family"));
        final String playingMode = playingThis ? seen.optString("mode") : "";
        final int playingRate = startRate, playingBits = startBits;
        final int[] pick = { Math.max(0, modeList.indexOf(playingMode)), startRate, startBits };
        final LinearLayout panel = Ui.column(this);
        panel.setBackground(Ui.box(this, Ui.surface(this), 28));
        panel.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 18));
        panel.addView(Ui.text(this, name, 22, primary(), true));
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(panel).create();
        final TextView go = Ui.text(this, "", 15, 0xFFFFFFFF, true);
        go.setGravity(Gravity.CENTER); go.setBackground(Ui.box(this, Ui.TEAL, 16));
        go.setPadding(0, Ui.dp(this, 15), 0, Ui.dp(this, 15));
        final Runnable[] redraw = new Runnable[1];
        final List<LinearLayout> rows = new ArrayList<>();
        class Group {
            void add(String title, List<String> labels, int[] values, int slot, boolean byIndex) {
                if (labels.size() < 2) return;
                TextView head = Ui.text(this_(), title, 12, secondary(), true);
                head.setPadding(0, Ui.dp(MainActivity.this, 18), 0, Ui.dp(MainActivity.this, 8));
                panel.addView(head);
                LinearLayout line = Ui.row(MainActivity.this);
                for (int i = 0; i < labels.size(); i++) {
                    final int index = i; final int value = values[i];
                    TextView chip = Ui.text(MainActivity.this, labels.get(i), 14, primary(), true);
                    chip.setGravity(Gravity.CENTER);
                    chip.setPadding(0, Ui.dp(MainActivity.this, 12), 0, Ui.dp(MainActivity.this, 12));
                    chip.setTag(new int[] { slot, byIndex ? index : value });
                    line.addView(chip, new LinearLayout.LayoutParams(0, WRAP, 1f) {{ setMargins(Ui.dp(MainActivity.this, 3), 0, Ui.dp(MainActivity.this, 3), 0); }});
                    Ui.tap(chip, () -> { pick[slot] = byIndex ? index : value; redraw[0].run(); });
                }
                panel.addView(line); rows.add(line);
            }
            Context this_() { return MainActivity.this; }
        }
        Group group = new Group();
        List<String> modeLabels = new ArrayList<>(); int[] modeValues = new int[modeList.size()];
        for (String m : modeList) modeLabels.add(modeLabel(m).isEmpty() ? m : modeLabel(m));
        group.add("MODE", modeLabels, modeValues, 0, true);
        List<String> rateLabels = new ArrayList<>(); int[] rateValues = new int[rateList.size()];
        for (int i = 0; i < rateList.size(); i++) { rateLabels.add(rateLabel(rateList.get(i)).replace(" kHz", "")); rateValues[i] = rateList.get(i); }
        group.add("SAMPLE RATE · kHz", rateLabels, rateValues, 1, false);
        List<String> bitLabels = new ArrayList<>(); int[] bitValues = new int[bitList.size()];
        for (int i = 0; i < bitList.size(); i++) { bitLabels.add(bitList.get(i) + " bit"); bitValues[i] = bitList.get(i); }
        group.add("BIT DEPTH", bitLabels, bitValues, 2, false);
        LinearLayout.LayoutParams goParams = new LinearLayout.LayoutParams(MATCH, WRAP); goParams.topMargin = Ui.dp(this, 22);
        if (rateList.size() > 1) {
            // Boxed above the button so it is read before switching.
            TextView hint = Ui.text(this, "If there is no sound after changing the sample rate, turn the headset off and on.", 13, primary(), false);
            hint.setBackground(Ui.box(this, Ui.surfaceHigh(this), 14));
            hint.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(MATCH, WRAP); hintParams.topMargin = Ui.dp(this, 20);
            panel.addView(hint, hintParams);
            goParams.topMargin = Ui.dp(this, 12);
        }
        panel.addView(go, goParams);
        redraw[0] = () -> {
            for (LinearLayout line : rows) for (int i = 0; i < line.getChildCount(); i++) {
                TextView chip = (TextView) line.getChildAt(i); int[] tag = (int[]) chip.getTag();
                boolean on = pick[tag[0]] == tag[1];
                chip.setBackground(Ui.box(this, on ? Ui.TEAL : Ui.surfaceHigh(this), 14));
                chip.setTextColor(on ? 0xFFFFFFFF : primary());
            }
            String mode = modeList.get(Math.min(pick[0], modeList.size() - 1));
            go.setText(T.f("Switch to %s", (modeList.size() > 1 ? (modeLabel(mode).isEmpty() ? mode : modeLabel(mode)) + " · " : "") + rateLabel(pick[1]) + " · " + pick[2] + " bit"));
        };
        redraw[0].run();
        Ui.tap(go, () -> {
            dialog.dismiss();
            String chosen = modeList.get(Math.min(pick[0], modeList.size() - 1));
            // The codec in use is already set exactly like this: nothing to switch.
            if (playingThis && chosen.equals(playingMode) && pick[1] == playingRate && pick[2] == playingBits) return;
            applyCodec(name, family, chosen, pick[1], pick[2]);
        });
        dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        dialog.show();
    }
    private void applyCodec(String name, String family, String mode, int rate, int bits) {
        switchTarget = name;
        final JSONObject now = playback == null ? null : playback.optJSONObject("device");
        final String address = now == null ? null : now.optString("address", null);
        perform(T.f("Switching to %s", name), () -> {
            JSONObject result = api.json("playback", 25, "select", "active", family, mode, Integer.toString(rate), Integer.toString(bits));
            if (result.optString("error", "").length() > 0 && !result.isNull("error")) return "!Android refused: " + result.optString("error");
            // Android applies the change a few seconds after the request; wait until the headset reports it.
            for (int attempt = 0; attempt < 9; attempt++) {
                pendingPlayback = result; // shown right when the loading state ends, so the old codec never flashes back
                // Done once the stack itself reports the new codec; the request flag alone can turn true while the old one is still reported.
                boolean reported = CodecMemory.seen(result.optJSONObject("observed"), family, mode, rate, bits);
                if (reported || (attempt >= 6 && matches(result, family, mode, rate, bits))) { CodecMemory.save(getApplicationContext(), address, family, mode, rate, bits); return "+" + T.f("Now using %s. No sound? Reconnect the headset.", name); }
                try { Thread.sleep(1500); } catch (InterruptedException e) { break; }
                try { result = api.json("playback", 20, "get", "active"); } catch (Exception ignored) { }
            }
            return "!" + T.f("Could not switch to %s. Reconnect the headset and retry.", name);
        });
    }
    private static boolean matches(JSONObject result, String family, String mode, int rate, int bits) {
        if (result.optBoolean("observation_matches_request")) return true;
        JSONObject seen = result.optJSONObject("observed");
        if (seen == null) return false;
        return family.equals(seen.optString("family")) && first(seen.optJSONArray("sample_rates_hz"), -1) == rate
            && first(seen.optJSONArray("bit_depths"), -1) == bits
            && (mode.equals("default") || mode.equals(seen.optString("mode")));
    }
    // ---- building blocks ---------------------------------------------------------------------

    private int primary() { return Ui.themeColor(this, android.R.attr.textColorPrimary); }
    private int secondary() { return Ui.dark(this) ? Ui.themeColor(this, android.R.attr.textColorSecondary) : 0xFF5F6368; }
    private void add(View view) { body.addView(view, Ui.params(this, MATCH, WRAP, 4)); }
    private static final String[] LANG_CODES = { "", "en", "ko", "ja", "zh", "es", "fr" };
    private static final String[] LANG_NAMES = { null, "English", "한국어", "日本語", "中文", "Español", "Français" };
    private String languageName() {
        String code = CodecMemory.prefs(this).getString("lang", "");
        for (int i = 1; i < LANG_CODES.length; i++) if (LANG_CODES[i].equals(code)) return LANG_NAMES[i];
        return T.t("System default");
    }
    private static final String[] THEME_CODES = { "", "light", "dark" };
    private String themeName() {
        String code = CodecMemory.prefs(this).getString("theme", "");
        return T.t(code.equals("light") ? "Light" : code.equals("dark") ? "Dark" : "System default");
    }
    private void pickTheme() {
        List<String> labels = new ArrayList<>();
        labels.add(T.t("System default")); labels.add(T.t("Light")); labels.add(T.t("Dark"));
        choose("Theme", labels, which -> {
            CodecMemory.prefs(this).edit().putString("theme", THEME_CODES[which]).apply();
            recreate();
        });
    }
    private void pickLanguage() {
        List<String> labels = new ArrayList<>();
        for (String name : LANG_NAMES) labels.add(name == null ? T.t("System default") : name);
        choose("Language", labels, which -> {
            CodecMemory.prefs(this).edit().putString("lang", LANG_CODES[which]).apply();
            recreate();
        });
    }
    private void section(String title) {
        TextView label = Ui.text(this, title.toUpperCase(Locale.ROOT), 12, secondary(), true);
        label.setPadding(Ui.dp(this, 8), Ui.dp(this, 16), 0, Ui.dp(this, 2));
        body.addView(label);
    }
    private void tip(String title, String text) {
        LinearLayout card = Ui.card(this, 20, 16);
        card.addView(Ui.text(this, title, 16, primary(), true));
        card.addView(Ui.text(this, text, 13, secondary(), false));
        add(card);
    }
    private void warning(String title, String text) {
        LinearLayout card = Ui.card(this, 20, 16);
        card.setBackground(Ui.box(this, 0x33F59E0B, 20));
        card.addView(Ui.text(this, title, 16, primary(), true));
        card.addView(Ui.text(this, text, 13, secondary(), false));
        add(card);
    }
    /** A tappable card. A null action makes it a plain information card. */
    private void row(String title, String summary, Runnable action, boolean enabled) {
        LinearLayout card = Ui.card(this, 20, 16);
        LinearLayout line = Ui.row(this);
        LinearLayout words = Ui.column(this);
        words.addView(Ui.text(this, title, 16, primary(), true));
        if (summary != null && !summary.isEmpty()) words.addView(Ui.text(this, summary, 13, secondary(), false));
        line.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1f));
        boolean live = action != null && enabled;
        if (live) line.addView(Ui.text(this, "›", 22, secondary(), false));
        card.addView(line);
        if (!enabled) card.setAlpha(0.5f);
        if (live) Ui.tap(card, action);
        add(card);
    }
    private void row(String title, String summary, Runnable action) { row(title, summary, action, true); }
    /** A full-width action button; filled for the main action of a screen. */
    private void button(String label, boolean filled, Runnable action) {
        TextView view = Ui.text(this, label, 15, filled ? 0xFFFFFFFF : primary(), true);
        view.setGravity(Gravity.CENTER);
        view.setBackground(Ui.box(this, filled ? Ui.TEAL : Ui.surfaceHigh(this), 16));
        view.setPadding(0, Ui.dp(this, 15), 0, Ui.dp(this, 15));
        if (working) view.setAlpha(0.5f); else Ui.tap(view, action);
        body.addView(view, Ui.params(this, MATCH, WRAP, 4));
    }

    // ---- pages -------------------------------------------------------------------------------

    private void render() {
        if (isFinishing() || isDestroyed() || body == null) return;
        final int top = scroll.getScrollY();
        tagline.setVisibility(page.equals("home") ? View.VISIBLE : View.GONE);
        titleView.setText(page.equals("home") ? "AHALLE" : page.equals("module") ? T.t("Settings") : T.t("About"));
        backButton.setVisibility(page.equals("home") ? View.GONE : View.VISIBLE);
        body.removeAllViews();
        if (error != null) {
            tip("starting".equals(errorKind) ? "AHALLE is still starting" : "session".equals(errorKind) ? "Module connection failed" : "AHALLE module unavailable", error);
            row("Request root and retry", "Request root and reconnect", () -> refresh(true));
            row("Open KernelSU", "Check AHALLE's root access in KernelSU", this::openKernelSu);
            row("Report a problem", "Saves a report and opens GitHub's new issue page. Reports of it working are welcome too.", this::reportProblem);
            row("Close", null, this::finish);
        } else {
            // A codec switch already shows on the headline card (progress, then the new codec); only problems get their own card.
            switch (page) {
            case "home": home(); break;
            case "module": module(); break;
            default: about();
            }
        }
        scroll.post(() -> scroll.scrollTo(0, top));
    }
    private void home() {
        String state = moduleState();
        JSONObject codec = codec();
        final boolean loading = updatedAt == 0; // The first module answer has not arrived yet.
        boolean on = !loading && codec.optBoolean("available");
        LinearLayout hero = Ui.column(this);
        final boolean enabling = state.equals("activating") && !loading;
        final boolean unsupported = state.equals("unsupported") && !loading;
        final boolean locked = (state.equals("inactive") || state.equals("unsupported")) && !loading;
        hero.setBackground(locked ? Ui.gradient(this, 0xFF450A0A, 0xFFB91C1C, 28) : Ui.gradient(this, Ui.INK, Ui.VIOLET, 28));
        hero.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 24));
        final boolean switching = working && switchTarget != null && on;
        LinearLayout top = Ui.row(this);
        TextView headline = Ui.text(this, switching ? "SWITCHING CODEC" : enabling ? "ENABLING" : loading ? "CONNECTING" : on ? "CONNECTED" : "NO HEADSET", 11, 0xCCFFFFFF, true);
        top.addView(headline, new LinearLayout.LayoutParams(0, WRAP, 1f));
        // Whether the patch is running, right on the headline card.
        int dotColor = state.equals("kept") ? 0xFF4ADE80 : state.equals("trial") || state.equals("activating") ? 0xFFFBBF24 : state.equals("inactive") || state.equals("unsupported") ? 0xFFF87171 : 0xFFD1D5DB;
        String pill = state.equals("kept") ? "Enabled" : state.equals("trial") ? "On trial" : state.equals("activating") ? "Enabling" : state.equals("inactive") ? "Disabled" : state.equals("unsupported") ? "Firmware not supported" : "Checking";
        LinearLayout status = Ui.row(this);
        status.setBackground(Ui.box(this, 0x59000000, 14));
        status.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        View dot = new View(this); dot.setBackground(Ui.box(this, dotColor, 8));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8)); dotParams.rightMargin = Ui.dp(this, 7);
        status.addView(dot, dotParams);
        status.addView(Ui.text(this, pill, 11, 0xFFFFFFFF, true));
        top.addView(status);
        final float unit = Ui.dp(this, 1);
        View reload = new View(this) {
            private final android.graphics.Paint line = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.Path head = new android.graphics.Path();
            // A circular arrow drawn around the exact centre of the button, so no font metrics can shift it.
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                float cx = getWidth() / 2f, cy = getHeight() / 2f, r = 6.5f * unit;
                line.setColor(0xFFFFFFFF); line.setStyle(android.graphics.Paint.Style.STROKE); line.setStrokeWidth(1.8f * unit);
                line.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                canvas.drawArc(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), -60, 290, false, line);
                double end = Math.toRadians(230);
                float ex = cx + (float) (r * Math.cos(end)), ey = cy + (float) (r * Math.sin(end));
                float tx = (float) -Math.sin(end), ty = (float) Math.cos(end), nx = (float) Math.cos(end), ny = (float) Math.sin(end);
                head.reset();
                head.moveTo(ex + tx * 4.5f * unit, ey + ty * 4.5f * unit);
                head.lineTo(ex + nx * 3.6f * unit, ey + ny * 3.6f * unit);
                head.lineTo(ex - nx * 3.6f * unit, ey - ny * 3.6f * unit);
                head.close();
                line.setStyle(android.graphics.Paint.Style.FILL);
                canvas.drawPath(head, line);
            }
        };
        reload.setBackground(Ui.box(this, 0x59000000, 15));
        reload.setContentDescription(T.t("Refresh"));
        LinearLayout.LayoutParams reloadParams = new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30));
        reloadParams.leftMargin = Ui.dp(this, 8);
        Ui.tap(reload, () -> { forcePlayback = true; spinReload = true; spin(reload); refresh(true); });
        // The icon turns until the module answers; automatic refreshes stay still.
        if (spinReload && refreshing) spin(reload);
        top.addView(reload, reloadParams);
        hero.addView(top);
        if (loading || on || enabling) hero.addView(Ui.text(this, enabling ? "Bluetooth restarts for a moment." : loading ? (connectStart > 0 && System.currentTimeMillis() - connectStart > 3000 ? "Run AHALLE through a root manager such as KernelSU, or grant AHALLE su permission." : "Connecting to module…") : connectionName(), 15, 0xFFFFFFFF, false));
        TextView big = Ui.text(this, switching ? switchTarget : enabling ? "Enabling…" : on ? codec.optString("name", "Unknown codec") : loading ? "" : "Connect a headset", 32, locked ? 0xFFFFFFFF : Ui.MINT, true);
        big.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4)); hero.addView(big);
        String spec = specLine(codec);
        if (on) spec = spec.isEmpty() ? (device().optBoolean("stream_started") ? T.t("Playing") : T.t("Idle"))
            : spec + " · " + (device().optBoolean("stream_started") ? T.t("Playing") : T.t("Idle"));
        hero.addView(Ui.text(this, switching ? "Reconnecting audio…" : enabling ? "" : on ? spec : loading ? "" : "", 13, 0xCCFFFFFF, false));
        if (switching || enabling) {
            android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(true);
            bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.MINT));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 6));
            lp.topMargin = Ui.dp(this, 14);
            hero.addView(bar, lp);
        }
        TextView phone = Ui.text(this, Build.MODEL + " · " + Build.VERSION.INCREMENTAL, 11, 0x99FFFFFF, false);
        phone.setPadding(0, Ui.dp(this, 12), 0, 0);
        hero.addView(phone);
        add(hero);
        updateBanner();
        if (state.equals("inactive") && !loading) {
            LinearLayout offer = Ui.card(this, 20, 18);
            offer.setBackground(Ui.gradient(this, 0xFF0F766E, 0xFF0B5F58, 20));
            offer.addView(Ui.text(this, "aptX HD · Adaptive · LL · Lossless", 17, 0xFFFFFFFF, true));
            offer.addView(Ui.text(this, "Unavailable until enabled.", 13, 0xE6FFFFFF, false));
            TextView go = Ui.text(this, "Enable", 16, 0xFF0F766E, true);
            go.setGravity(Gravity.CENTER);
            go.setBackground(Ui.box(this, 0xFFFFFFFF, 14));
            go.setPadding(0, Ui.dp(this, 13), 0, Ui.dp(this, 13));
            LinearLayout.LayoutParams goParams = new LinearLayout.LayoutParams(MATCH, WRAP);
            goParams.topMargin = Ui.dp(this, 14);
            offer.addView(go, goParams);
            if (!working) Ui.tap(offer, this::activate);
            add(offer);
        }
        if (unsupported) {
            // The firmware changed and the patched files could not be made: nothing is applied, stock stays.
            LinearLayout notice = Ui.card(this, 20, 18);
            notice.setBackground(Ui.gradient(this, 0xFF7F1D1D, 0xFFB91C1C, 20));
            notice.addView(Ui.text(this, "This firmware is not supported yet", 17, 0xFFFFFFFF, true));
            notice.addView(Ui.text(this, "AHALLE could not make its files for the new firmware. Nothing was changed and Bluetooth is in its default state.", 13, 0xE6FFFFFF, false));
            notice.addView(Ui.text(this, "Install the AHALLE version that supports this firmware when it is released.", 13, 0xE6FFFFFF, false));
            TextView save = Ui.text(this, "Report a problem", 16, 0xFFB91C1C, true);
            save.setGravity(Gravity.CENTER);
            save.setBackground(Ui.box(this, 0xFFFFFFFF, 14));
            save.setPadding(0, Ui.dp(this, 13), 0, Ui.dp(this, 13));
            LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(MATCH, WRAP);
            saveParams.topMargin = Ui.dp(this, 14);
            notice.addView(save, saveParams);
            if (!working) Ui.tap(notice, this::reportProblem);
            add(notice);
        }
        if (!loading && !enabling) codecCards();
        LinearLayout links = Ui.row(this);
        String[][] pages = {{"module", "Settings"}, {"about", "About"}};
        for (String[] item : pages) {
            LinearLayout box = Ui.card(this, 20, 14);
            TextView label = Ui.text(this, item[1], 14, primary(), true); label.setGravity(Gravity.CENTER); box.addView(label);
            Ui.tap(box, () -> show(item[0]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            links.addView(box, lp);
        }
        body.addView(links, new LinearLayout.LayoutParams(MATCH, WRAP));
    }
    /** One card per codec this phone can send; the in-use codec first, unsupported ones last and dimmed. */
    private void codecCards() {
        JSONObject connected = playback.optJSONObject("device");
        if (connected == null || !connected.optBoolean("connected")) {
            row("Connect a Bluetooth device", "Open Android Bluetooth settings", this::androidSettings);
            return;
        }
        JSONArray all = array(playback, "local");
        if (all.length() == 0) all = array(playback, "selectable");
        JSONObject observed = playback.optJSONObject("observed");
        final int inUse = observed == null ? -2 : observed.optInt("type", -2);
        List<JSONObject> order = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null) order.add(all.optJSONObject(i));
        Collections.sort(order, (a, b) -> Integer.compare(rank(a, inUse), rank(b, inUse)));
        for (JSONObject codec : order) {
            int type = codec.optInt("type", -1);
            final JSONObject peer = peerCodec(type);
            boolean selectable = canSelect(peer), current = type == inUse;
            LinearLayout card = Ui.card(this, 20, 16);
            if (current) card.setBackground(Ui.gradient(this, 0xFF0F766E, 0xFF0B5F58, 20));
            LinearLayout line = Ui.row(this);
            LinearLayout words = Ui.column(this);
            words.addView(Ui.text(this, codec.optString("name", "Codec"), 17, current ? 0xFFFFFFFF : primary(), true));
            words.addView(Ui.text(this, current ? specLine(codec()) : peer == null ? "Not supported by this headset" : selectable ? supportLine(peer) : "Supported · not selectable",
                12, current ? 0xE6FFFFFF : secondary(), false));
            line.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1f));
            line.addView(current ? Ui.chip(this, "IN USE", 0x40000000, 0xFFFFFFFF)
                : peer == null ? Ui.chip(this, "UNSUPPORTED", 0x22808080, secondary())
                : Ui.chip(this, selectable ? (choiceCount(peer) == 1 ? "SWITCH" : "OPTIONS") : "INFO", selectable ? Ui.TEAL : 0x22808080, selectable ? 0xFFFFFFFF : secondary()));
            final boolean again = current && selectable && choiceCount(peer) > 1;
            if (again) line.addView(Ui.text(this, "›", 22, 0xE6FFFFFF, false));
            card.addView(line);
            if (peer == null || (working && switchTarget != null)) card.setAlpha(0.75f);
            if (selectable && !working && (!current || again)) Ui.tap(card, () -> chooseCodec(peer));
            add(card);
        }
    }
    /** What the headset offers for a codec, e.g. "44.1 · 48 kHz · 16 / 24 bit". */
    private String supportLine(JSONObject peer) {
        List<String> rates = new ArrayList<>(), bits = new ArrayList<>();
        for (int r : distinct(array(peer, "sample_rates_hz"), false, 0)) rates.add(rateLabel(r).replace(" kHz", ""));
        for (int b : distinct(array(peer, "bit_depths"), false, 0)) bits.add(Integer.toString(b));
        String text = String.join(" / ", rates) + " kHz · " + String.join(" / ", bits) + " bit";
        JSONArray modes = array(peer, "modes");
        return modes.length() > 1 ? text + " · " + modeText(modes) : text;
    }
    private static String modeText(JSONArray modes) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < modes.length(); i++) out.add(modeLabel(modes.optString(i)).isEmpty() ? modes.optString(i) : modeLabel(modes.optString(i)));
        return String.join(" / ", out);
    }
    private int rank(JSONObject codec, int inUse) {
        int type = codec.optInt("type", -1);
        if (type == inUse) return 0;
        JSONObject peer = peerCodec(type);
        return peer == null ? 3 : canSelect(peer) ? 1 : 2;
    }
    private void extras() {
        LinearLayout memory = Ui.card(this, 20, 18);
        LinearLayout head = Ui.row(this);
        LinearLayout words = Ui.column(this);
        words.addView(Ui.text(this, "Remember my codec", 16, primary(), true));
        words.addView(Ui.text(this, "Reapply your last codec on reconnect", 13, secondary(), false));
        head.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1f));
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setChecked(CodecMemory.enabled(this));
        toggle.setOnCheckedChangeListener((view, on) -> { CodecMemory.enable(this, on); render(); });
        head.addView(toggle);
        memory.addView(head);
        add(memory);
        if (needsNearbyPermission()) {
            warning("One permission is missing", "Needs the Nearby devices permission to detect connections.");
            button("Allow nearby devices", true, this::askNearbyPermission);
        }
    }
    private void module() {
        final String state = moduleState();
        final boolean trial = state.equals("trial"), kept = state.equals("kept"), off = state.equals("inactive"), busyEnabling = state.equals("activating");
        int from = kept ? 0xFF0F766E : trial ? 0xFF78350F : off ? 0xFF7F1D1D : 0xFF374151;
        int to = kept ? 0xFF0B5F58 : trial ? 0xFF92400E : off ? 0xFFB91C1C : 0xFF4B5563;
        LinearLayout hero = Ui.column(this);
        hero.setBackground(Ui.gradient(this, from, to, 28));
        hero.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 24));
        hero.addView(Ui.text(this, "ENABLER", 11, 0xE6FFFFFF, true));
        TextView big = Ui.text(this, kept ? "Enabled" : trial ? "On trial" : busyEnabling ? "Enabling…" : off ? "Disabled" : "Checking…", 32, 0xFFFFFFFF, true);
        big.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6)); hero.addView(big);
        hero.addView(Ui.text(this, kept ? "aptX HD, Adaptive, LL and Lossless are available."
            : trial ? "Testing. Check the sound, then tap Keep enabled. Auto-disables in 15 min."
            : busyEnabling ? "Bluetooth restarts for a moment."
            : off ? "Stock Bluetooth. aptX HD, Adaptive, LL and Lossless are hidden."
            : (moduleStatus == null || moduleStatus.isEmpty() ? "Checking…" : moduleStatus), 14, 0xE6FFFFFF, false));
        add(hero);
        section("Enabler");
        if (trial) {
            row("Keep enabled", "Stays enabled after reboot",
                () -> confirm("Keep the codecs enabled?", "Keep only if the sound is fine.", "Keep",
                    () -> perform("Keeping it enabled", () -> { api.call("confirm", 60, "heard"); return "OK:Kept enabled."; })), !working);
            row("Disable now", "Restore stock now", this::rollback, !working);
        } else if (kept) {
            row("Disable", "Restore stock until re-enabled", this::rollback, !working);
        } else if (!busyEnabling) {
            row("Enable codecs", "Bluetooth reconnects briefly.", this::activate, !working);
        }
        section("Headset");
        extras();
        section("App");
        row("Theme", themeName(), this::pickTheme);
        row("Language", languageName(), this::pickLanguage);
        section("Updates");
        updatesCard();
        row("Update channel", UpdateCheck.beta(this) ? "Beta" : "Stable", this::pickChannel);
        row("Check now", null, this::checkUpdateNow, !updateBusy);
        section("If something seems wrong");
        row("Check again", "Reload module status", () -> perform("Checking", () -> { moduleStatus = api.call("control", 30, "status"); return "OK:Updated."; }), !working);
        row("Enable again", "Apply again, e.g. after Bluetooth restarts", this::activate, !working && !busyEnabling);
        row("Save report", "Saves the report as a file only. Use it to send the report somewhere other than GitHub.", this::saveReport, !working);
        row("Report a problem", "Saves a report and opens GitHub's new issue page. Reports of it working are welcome too.", this::reportProblem, !working);
    }
    private boolean updateBusy;
    private void pickChannel() {
        List<String> labels = new ArrayList<>();
        labels.add(T.t("Stable") + "\n" + T.t("Final releases only."));
        labels.add(T.t("Beta") + "\n" + T.t("Final releases and test builds.") + "\n" + T.t("Test builds may have problems."));
        choose("Update channel", labels, which -> {
            boolean beta = which == 1;
            if (beta == UpdateCheck.beta(this)) return;
            UpdateCheck.channel(this, beta);
            if (UpdateCheck.enabled(this)) autoCheckUpdate();
            render();
        });
    }
    private boolean spinReload;
    private void spin(View icon) {
        android.animation.ObjectAnimator turn = android.animation.ObjectAnimator.ofFloat(icon, View.ROTATION, 0f, 360f);
        turn.setDuration(900); turn.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        turn.setInterpolator(new android.view.animation.LinearInterpolator());
        turn.start();
    }
    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "0"; }
    }
    private void updateBanner() {
        final String version = UpdateCheck.newerVersion(this, versionName());
        final String url = UpdateCheck.pageUrl(this);
        if (version == null || url == null) return;
        row(T.f("AHALLE %s is available", version), "Open", () -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))); } catch (Exception e) { toast("Something went wrong"); }
        });
    }
    private void updatesCard() {
        LinearLayout card = Ui.card(this, 20, 18);
        LinearLayout head = Ui.row(this);
        LinearLayout words = Ui.column(this);
        words.addView(Ui.text(this, "Check for updates", 16, primary(), true));
        words.addView(Ui.text(this, "Look for a newer AHALLE on GitHub when the app opens.", 13, secondary(), false));
        head.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1f));
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setChecked(UpdateCheck.enabled(this));
        toggle.setOnCheckedChangeListener((view, on) -> { UpdateCheck.enable(this, on); if (on) autoCheckUpdate(); render(); });
        head.addView(toggle);
        card.addView(head);
        add(card);
    }
    /** Runs the check in the background when it is turned on and a day has passed. */
    private void autoCheckUpdate() {
        if (!UpdateCheck.due(this) || updateBusy) return;
        updateBusy = true;
        workers.execute(() -> { UpdateCheck.run(getApplicationContext()); ui.post(() -> { updateBusy = false; render(); }); });
    }
    /** Tells the user a newer release exists and offers to open its GitHub page. Nothing is downloaded. */
    private void offerUpdate(String version) {
        final String url = UpdateCheck.pageUrl(this);
        AlertDialog.Builder box = new AlertDialog.Builder(this).setTitle(T.f("AHALLE %s is available", version));
        if (url != null) box.setPositiveButton(T.t("Open release page"), (dialog, which) -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))); } catch (Exception e) { toast("Something went wrong"); }
        });
        box.setNegativeButton(T.t("Later"), null).show();
    }
    private void checkUpdateNow() {
        if (updateBusy) return;
        updateBusy = true; render();
        workers.execute(() -> {
            final boolean done = UpdateCheck.run(getApplicationContext());
            ui.post(() -> {
                updateBusy = false;
                final String newer = done ? UpdateCheck.newerVersion(this, versionName()) : null;
                if (!done) toast("Could not check for updates.");
                else if (newer == null) toast("You have the latest version.");
                else offerUpdate(newer);
                render();
            });
        });
    }
    private String report;
    private boolean openIssueAfterSave;
    private static final String ISSUE_FORM = "https://github.com/EomukP/AHALLE/issues/new?template=test-report.md";
    /** Saves the report like Save report, then opens the empty GitHub issue form; nothing is put in the address. */
    private void reportProblem() { openIssueAfterSave = true; saveReport(); }
    private void saveReport() {
        workers.execute(() -> {
            String facts;
            try { facts = api.call("report", 30); } catch (Exception e) { facts = "(details unavailable: " + clean(e) + ")\n"; }
            // Device facts first; the rest of the module output follows the module status.
            int cut = facts.indexOf("== stock files ==");
            final String device = cut < 0 ? facts : facts.substring(0, cut), rest = cut < 0 ? "" : facts.substring(cut);
            StringBuilder text = new StringBuilder("AHALLE report\n");
            try { text.append("app ").append(getPackageManager().getPackageInfo(getPackageName(), 0).versionName).append('\n'); } catch (Exception ignored) { }
            text.append("\n== device ==\n").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(" / ").append(Build.DISPLAY).append(" / Android ").append(Build.VERSION.RELEASE).append('\n').append(device);
            text.append("== module ==\n").append(moduleStatus == null ? "" : moduleStatus).append("\n\n").append(rest);
            text.append("\n== status ==\n").append(pretty(snapshot)).append("\n\n== codecs ==\n").append(pretty(playback)).append('\n');
            // Keep the headset's Bluetooth address private: only the first three bytes stay.
            final String masked = text.toString().replaceAll("(?i)\\b([0-9a-f]{2}(?::[0-9a-f]{2}){2}):[0-9a-f]{2}:[0-9a-f]{2}:[0-9a-f]{2}\\b", "$1:xx:xx:xx");
            ui.post(() -> {
                report = masked;
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE, "ahalle-report.txt");
                try { startActivityForResult(intent, 31); } catch (Exception e) { openIssueAfterSave = false; dialog("Something went wrong", clean(e)); }
            });
        });
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 31) return;
        final boolean openIssue = openIssueAfterSave; openIssueAfterSave = false;
        if (result != RESULT_OK || data == null || data.getData() == null || report == null) return;
        final android.net.Uri uri = data.getData(); final String body = report; report = null;
        workers.execute(() -> {
            String outcome;
            boolean saved = false;
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) { out.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8)); outcome = "Report saved."; saved = true; }
            catch (Exception e) { outcome = clean(e); }
            final String shown = outcome; final boolean open = openIssue && saved;
            ui.post(() -> {
                toast(open ? "Report saved. Attach it to the issue." : shown);
                if (open) { try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(ISSUE_FORM))); } catch (Exception e) { toast("Something went wrong"); } }
            });
        });
    }
    private void activate() {
        confirm("Enable the codecs?", "Bluetooth disconnects for a few seconds.", "Enable",
            () -> perform("Enabling codecs", () -> { api.call("apply", 180); return "OK:Enabled. Reconnect your headset."; }));
    }
    private void rollback() {
        confirm("Disable the codecs?", "Bluetooth disconnects for a few seconds. Stock is restored.", "Disable",
            () -> perform("Disabling codecs", () -> { api.call("confirm", 180, "revoke"); return "OK:Disabled."; }));
    }
    private void about() {
        LinearLayout id = Ui.card(this, 24, 20);
        id.addView(Ui.text(this, "AHALLE", 26, primary(), true));
        id.addView(Ui.text(this, "aptX HD · Adaptive · LL · Lossless Enabler", 14, secondary(), false));
        TextView version = Ui.text(this, T.f("Version %s", versionName()), 12, secondary(), false);
        version.setPadding(0, Ui.dp(this, 10), 0, 0); id.addView(version);
        add(id);
        LinearLayout what = Ui.card(this, 20, 18);
        what.addView(Ui.text(this, "What does it do?", 16, primary(), true));
        what.addView(Ui.text(this, "Enables the aptX HD, Adaptive, LL and Lossless codecs that are disabled on Galaxy devices. System files are not modified; Disable or a reboot restores stock.", 13, secondary(), false));
        add(what);
        LinearLayout chips = Ui.card(this, 20, 18);
        chips.addView(Ui.text(this, "Verified models", 16, primary(), true));
        chips.addView(Ui.text(this, "Verified on Snapdragon Galaxy devices (Galaxy Z Fold7, Galaxy S25, Galaxy S25+). On Exynos Galaxy devices, only the aptX HD codec is expected to work, but this has not been verified.", 13, secondary(), false));
        add(chips);
        LinearLayout credit = Ui.card(this, 20, 18);
        credit.addView(Ui.text(this, "Credits", 16, primary(), true));
        credit.addView(Ui.text(this, "Based on Shizuka by EmilyTsum.\nAHALLE is a project that runs on Galaxy devices as a single module, with no separate port for each model. Made by EomukP.", 13, secondary(), false));
        add(credit);
        LinearLayout legal = Ui.card(this, 20, 18);
        legal.addView(Ui.text(this, "License", 16, primary(), true));
        legal.addView(Ui.text(this, "GNU General Public License v2.0 only. The source ships with every release.\n\nUnofficial. Not affiliated with Samsung or Qualcomm. aptX is a trademark of Qualcomm Technologies.", 13, secondary(), false));
        add(legal);
    }
}
