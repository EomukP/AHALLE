// SPDX-License-Identifier: GPL-2.0-only
// Copyright (C) EmilyTsum (original Shizuka)
// Copyright (C) 2026 EomukP (AHALLE modifications)
package io.github.eomukp.ahalle;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;

/** Fixed module APIs over a temporary root session (KernelSU Action or the app's own su request). */
final class RootApi {
    static final String MODULE = "/data/adb/modules/ahalle";
    private static final int MAX_HEADER = 1024 * 1024;
    volatile String lastOutput = "No command has run yet.";
    private volatile String socketName;
    private volatile long generation;

    static final class Unavailable extends IllegalStateException {
        final String kind;
        Unavailable(String kind, String message) { super(message); this.kind = kind; }
    }
    void bind(String socket) {
        socketName = socket != null && socket.matches("ahalle-settings-[a-f0-9-]{36}") ? socket : null;
        generation++;
    }
    long generation() { return generation; }
    /**
     * Connects to the bridge the module opened at boot, whose socket name it wrote into this app's
     * private folder. Returns false (and stays unbound) when there is none or it no longer answers.
     */
    boolean usePublished(java.io.File file) {
        try {
            byte[] data = new byte[128];
            int length;
            try (java.io.FileInputStream in = new java.io.FileInputStream(file)) { length = in.read(data); }
            if (length < 1) return false;
            String name = new String(data, 0, length, StandardCharsets.UTF_8).trim();
            if (!name.matches("ahalle-settings-[a-f0-9-]{36}")) return false;
            bind(name);
            try (LocalSocket test = connect(5)) { return true; }
        } catch (Exception unavailable) {
            bind(null);
            return false;
        }
    }
    boolean bound() { return socketName != null; }
        /**
     * Starts the module's root bridge through a granted su, for launches outside KernelSU Action.
     * The command is fixed; only the app's own numeric UID is substituted.
     */
    void startWithSu(int uid) throws Exception {
        if (uid < 10000) throw new IllegalArgumentException("Invalid app UID");
        Process process;
        try {
            process = new ProcessBuilder("su", "-c", "/data/adb/ksu/bin/busybox sh " + MODULE + "/settings-bridge.sh start " + uid + " persistent")
                .redirectErrorStream(true).start();
        } catch (java.io.IOException missing) {
            throw new Unavailable("session", "Root is not available. Run AHALLE through a root manager such as KernelSU, or grant AHALLE su permission, then retry.");
        }
        process.getOutputStream().close();
        final java.io.ByteArrayOutputStream captured = new java.io.ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            try (java.io.InputStream in = process.getInputStream()) {
                byte[] buffer = new byte[1024]; int count;
                while ((count = in.read(buffer)) > 0 && captured.size() < 8192) captured.write(buffer, 0, count);
            } catch (Exception ignored) { }
        }, "root-start-output");
        reader.setDaemon(true); reader.start();
        if (!process.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new Unavailable("session", "Root did not answer. Grant AHALLE su permission in your root manager, then retry.");
        }
        reader.join(1000);
        String text = new String(captured.toByteArray(), StandardCharsets.UTF_8).trim();
        String last = text.isEmpty() ? "" : text.substring(text.lastIndexOf('\n') + 1).trim();
        if (process.exitValue() != 0 || !last.matches("ahalle-settings-[a-f0-9-]{36}"))
            throw new Unavailable("session", text.isEmpty()
                ? "Root was not granted to AHALLE. Run AHALLE through a root manager such as KernelSU, or grant AHALLE su permission, then retry." : text);
        bind(last);
    }
    private static Unavailable ended() {
        return new Unavailable("session", ENDED);
    }
    private java.io.File published;
    /** The file where the module writes the name of its current bridge socket. */
    void publishedFile(java.io.File file) { published = file; }
    private String publishedName() {
        try {
            byte[] data = new byte[128];
            int length;
            try (java.io.FileInputStream in = new java.io.FileInputStream(published)) { length = in.read(data); }
            if (length < 1) return null;
            String name = new String(data, 0, length, StandardCharsets.UTF_8).trim();
            return name.matches("ahalle-settings-[a-f0-9-]{36}") ? name : null;
        } catch (Exception none) {
            return null;
        }
    }
    /** If the bridge was replaced (the module started a new one), follow it once instead of failing. */
    private LocalSocket connect(int timeout) throws Exception {
        try {
            return open(socketName, timeout);
        } catch (Unavailable first) {
            if (published == null || !ENDED.equals(first.getMessage())) throw first;
            String fresh = publishedName();
            if (fresh == null || fresh.equals(socketName)) throw first;
            socketName = fresh; // Same session generation: the request in flight keeps its result.
            return open(fresh, timeout);
        }
    }
    private static final String ENDED = "The root session has ended. Retry to request root again.";
    private LocalSocket open(String name, int timeout) throws Exception {
        if (name == null) throw ended();
        LocalSocket socket = new LocalSocket();
        try {
            socket.connect(new LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT));
            socket.setSoTimeout((timeout + 10) * 1000);
            if (socket.getPeerCredentials() == null || socket.getPeerCredentials().getUid() != 0)
                throw new Unavailable("session", "The module session could not be authenticated. Retry to start a new root session.");
            return socket;
        } catch (Exception error) {
            try { socket.close(); } catch (Exception ignored) { }
            if (error instanceof Unavailable) throw error;
            throw ended();
        }
    }
    private static void send(DataOutputStream output, JSONObject request) throws Exception {
        byte[] bytes = request.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 16384) throw new IllegalArgumentException("Module request exceeds its limit");
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }
    private static JSONObject header(DataInputStream input) throws Exception {
        int size = input.readInt();
        if (size < 2 || size > MAX_HEADER) throw new IllegalStateException("Invalid module response length");
        byte[] bytes = new byte[size];
        input.readFully(bytes);
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }
    private static void requireOk(JSONObject response) throws Exception {
        if (!response.optBoolean("ok")) {
            String text = response.optString("output", response.optString("error", "The module request was rejected."));
            if (text.contains("module_unavailable") || text.contains("module is unavailable"))
                throw new Unavailable("module", "The AHALLE KernelSU module is missing, disabled or marked for removal. Reopen its module Action after enabling it.");
            throw new IllegalStateException(text);
        }
    }

    String call(String script, int timeout, String... arguments) throws Exception {
        if (!script.matches("status|config|playback|control|apply|confirm|compat|report"))
            throw new IllegalArgumentException("Unknown module API");
        if (timeout < 1 || timeout > 180 || arguments.length > 16)
            throw new IllegalArgumentException("Invalid module request");
        JSONArray args = new JSONArray();
        for (String argument : arguments) {
            if (argument.length() > 1024) throw new IllegalArgumentException("Module argument exceeds its limit");
            args.put(argument);
        }
        JSONObject request = new JSONObject().put("kind", "call").put("script", script)
            .put("args", args).put("timeout", timeout);
        try (LocalSocket socket = connect(timeout)) {
            DataOutputStream output = new DataOutputStream(socket.getOutputStream());
            DataInputStream input = new DataInputStream(socket.getInputStream());
            send(output, request);
            JSONObject response = header(input);
            requireOk(response);
            String text = response.optString("output", "").trim();
            lastOutput = script + ".sh " + String.join(" ", arguments) + "\n\n" + text;
            if (response.optInt("exit", 1) != 0) throw new IllegalStateException(text.isEmpty()
                ? "The module command did not complete successfully." : text);
            return text;
        } catch (java.io.IOException closed) { throw ended(); }
    }

    JSONObject json(String script, int timeout, String... arguments) throws Exception {
        String output = call(script, timeout, arguments);
        String[] lines = output.split("\\r?\\n");
        for (int index = lines.length - 1; index >= 0; index--) {
            if (lines[index].trim().startsWith("{")) {
                try { return new JSONObject(lines[index]); } catch (Exception ignored) { }
            }
        }
        throw new IllegalStateException("The module returned no structured result. Update the AHALLE module.");
    }
}
