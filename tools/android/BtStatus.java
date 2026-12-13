// SPDX-License-Identifier: GPL-2.0-only
import android.bluetooth.*;
import android.content.Context;
import android.media.AudioManager;
import android.os.Looper;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** A read-only snapshot. Never changes connection policy, routing or codec preferences. */
public class BtStatus {
    static Context context;
    static BluetoothAdapter adapter;
    static BluetoothProfiles profiles;
    static final JSONArray errors = new JSONArray();
    static boolean finished;
    static Path moduleRoot;
    static final Path DATA = Paths.get("/data/adb/ahalle");
    static Object call(Object target, String name, Class<?>[] types, Object... args)
        throws Exception {
        return BluetoothRuntime.call(target, name, types, args);
    }
    static Object get(Object target, String name) throws Exception {
        return call(target, name, new Class<?>[] {});
    }
    static String read(String path) throws Exception {
        Path p = Paths.get(path);
        if (!Files.isRegularFile(p) || Files.size(p) > 65536)
            return "";
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8).trim();
    }
    static synchronized void error(String scope, Exception e) {
        errors.put(scope + ": " + e.getClass().getSimpleName());
    }
    static JSONArray numericFlags(Object codec, String prefix, int mask) throws Exception {
        TreeSet<Integer> values = new TreeSet<>();
        for (Field f : codec.getClass().getFields()) {
            String name = f.getName();
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != int.class ||
                !name.startsWith(prefix))
                continue;
            String suffix = name.substring(prefix.length());
            if (!suffix.matches("[0-9]+"))
                continue;
            int flag = f.getInt(null);
            if (flag != 0 && (mask & flag) == flag)
                values.add(Integer.parseInt(suffix));
        }
        return new JSONArray(values);
    }
    static String deviceProfile() throws Exception {
        return moduleRoot == null ? "" : read(moduleRoot.resolve("device-profile").toString());
    }
    static JSONObject codec(Object c, boolean le) throws Exception {
        JSONObject j = new JSONObject();
        if (c == null)
            return j.put("available", false);
        j.put("available", true);
        int type = ((Number)get(c, "getCodecType")).intValue();
        j.put("type", type);
        String profile = deviceProfile();
        String name = null;
        try {
            name = (String)get(c, "getCodecName");
        } catch (UnsupportedOperationException e) {
            Matcher match = Pattern.compile("codecName[:=]([^,}\\]]+)").matcher(c.toString());
            if (match.find()) name = match.group(1).trim();
        }
        j.put("lossless_selection", CodecPresentation.losslessSelection(profile, le, type));
        j.put("name", CodecPresentation.name(profile, le, type, name));
        int rate = ((Number)get(c, "getSampleRate")).intValue();
        int bits = ((Number)get(c, "getBitsPerSample")).intValue();
        j.put("sample_rates_hz", numericFlags(c, "SAMPLE_RATE_", rate));
        j.put("bit_depths", numericFlags(c, "BITS_PER_SAMPLE_", bits));
        if (!le) {
            long mode = ((Number)get(c, "getCodecSpecific1")).longValue();
            j.put("mode", CodecPresentation.mode(profile, type, mode));
        } else {
            int duration = ((Number)get(c, "getFrameDuration")).intValue();
            j.put("frame_durations_us", numericFlags(c, "FRAME_DURATION_", duration));
            j.put("octets_per_frame", get(c, "getOctetsPerFrame"));
        }
        return j;
    }
    static JSONObject route() throws Exception {
        JSONObject j = new JSONObject();
        Class<?> audio = Class.forName("android.media.AudioSystem");
        int devices =
            ((Number)audio.getMethod("getDevicesForStream", int.class).invoke(null, AudioManager.STREAM_MUSIC)).intValue();
        JSONArray names = new JSONArray();
        int bluetoothMask = 0, leMask = 0;
        for (Field f : audio.getFields()) {
            String n = f.getName();
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != int.class ||
                !n.startsWith("DEVICE_OUT_"))
                continue;
            if (!(n.startsWith("DEVICE_OUT_BLUETOOTH_A2DP") || n.startsWith("DEVICE_OUT_BLE_") ||
                  n.equals("DEVICE_OUT_SPEAKER") || n.equals("DEVICE_OUT_WIRED_HEADSET") ||
                  n.equals("DEVICE_OUT_WIRED_HEADPHONE")))
                continue;
            int value = f.getInt(null);
            if (value != 0 && (devices & value) == value) {
                names.put(n.substring("DEVICE_OUT_".length()));
                if (n.startsWith("DEVICE_OUT_BLE_"))
                    leMask |= value;
                if (n.startsWith("DEVICE_OUT_BLUETOOTH_A2DP"))
                    bluetoothMask |= value;
            }
        }
        j.put("devices", names);
        j.put("transport", leMask != 0 ? "LE Audio" : bluetoothMask != 0 ? "A2DP" : "Other");
        j.put("source", "AudioSystem media route");
        AudioManager manager = (AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        j.put("audio_mode", manager.getMode());
        return j;
    }
    static JSONArray active(int id) throws Exception {
        JSONArray out = new JSONArray();
        BluetoothProfile profile = profiles == null ? null : profiles.get(id);
        if (profile == null)
            return out;
        List<?> devices =
            (List<?>)call(adapter, "getActiveDevices", new Class<?>[] {int.class}, id);
        if (devices == null) return out;
        for (Object one : devices) {
            if (!(one instanceof BluetoothDevice))
                continue;
            BluetoothDevice d = (BluetoothDevice)one;
            JSONObject j = new JSONObject();
            // Device addresses are deliberately omitted from UI and copied snapshots.
            j.put("device", d.getName() == null ? "Bluetooth device" : d.getName());
            j.put("transport", id == BluetoothProfile.LE_AUDIO ? "LE Audio" : "A2DP");
            if (id == BluetoothProfile.A2DP) {
                try {
                    j.put("stream_started", call(profile, "isA2dpPlaying",
                                                 new Class<?>[] {BluetoothDevice.class}, d));
                } catch (Exception e) {
                    error("A2DP stream state", e);
                }
            }
            try {
                Object c;
                if (id == BluetoothProfile.LE_AUDIO) {
                    int group = ((Number)call(profile, "getGroupId",
                                              new Class<?>[] {BluetoothDevice.class}, d))
                                    .intValue();
                    Object status =
                        call(profile, "getCodecStatus", new Class<?>[] {int.class}, group);
                    c = status == null ? null : get(status, "getOutputCodecConfig");
                } else {
                    Object status =
                        call(profile, "getCodecStatus", new Class<?>[] {BluetoothDevice.class}, d);
                    c = status == null ? null : get(status, "getCodecConfig");
                }
                j.put("codec", codec(c, id == BluetoothProfile.LE_AUDIO));
            } catch (Exception e) {
                j.put("codec", new JSONObject().put("available", false));
                error("codec", e);
            }
            out.put(j);
        }
        return out;
    }
    static JSONObject selectionSnapshot() throws Exception {
        JSONObject result = new JSONObject().put("collected_at_ms", System.currentTimeMillis())
            .put("bluetooth_enabled", adapter != null && adapter.isEnabled());
        JSONObject media;
        try { media = route(); }
        catch (Exception e) { error("media route", e); media = new JSONObject().put("transport", "Unknown"); }
        JSONArray devices = new JSONArray();
        for (int id : new int[] {BluetoothProfile.LE_AUDIO, BluetoothProfile.A2DP}) {
            try {
                JSONArray items = active(id);
                for (int i = 0; i < items.length(); i++) devices.put(items.get(i));
            } catch (Exception e) { error("active profile " + id, e); }
        }
        return result.put("route", media).put("devices", devices);
    }
    static void finish() {
        if (finished)
            return;
        finished = true;
        JSONObject result = new JSONObject();
        String fallback = null;
        try {
            result = selectionSnapshot().put("schema", 1);
            JSONObject r = result.getJSONObject("route");
            JSONArray devices = result.getJSONArray("devices");
            result.put("lossless_transmission", "Unverified");
            result.put("errors", errors);
        } catch (Exception e) {
            fallback = "{\"schema\":1,\"error\":\"Status snapshot failed\"}";
        } finally {
            if (profiles != null) profiles.close();
            System.out.println(fallback == null ? result.toString() : fallback);
            System.exit(0);
        }
    }
    public static void main(String[] args) {
        try {
            if (args.length > 1) throw new IllegalArgumentException("optional module root only");
            moduleRoot = args.length == 1 ? Paths.get(args[0]) : null;
            BluetoothRuntime runtime = BluetoothRuntime.connect();
            context = runtime.context;
            adapter = runtime.adapter;
            if (adapter == null || !adapter.isEnabled()) {
                finish();
                return;
            }
            profiles = new BluetoothProfiles(runtime,
                new int[] {BluetoothProfile.A2DP, BluetoothProfile.LE_AUDIO},
                (id, operation, exception) -> error("profile " + id + " " + operation, exception));
            profiles.start(2500, BtStatus::finish);
            Looper.loop();
        } catch (Exception e) {
            error("Bluetooth service", e);
            finish();
        }
    }
}
