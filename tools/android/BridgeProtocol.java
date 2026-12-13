// SPDX-License-Identifier: GPL-2.0-only
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.Pattern;

/** Bounded framing and command validation shared by the local settings bridge. */
final class BridgeProtocol {
    static final int MAX_REQUEST = 16 * 1024, MAX_RESPONSE = 1024 * 1024;
    static final int MAX_OUTPUT = 1024 * 1024, MAX_ARGS = 16, MAX_ARG_BYTES = 256;
    static final String BUSYBOX = "/data/adb/ksu/bin/busybox";
    private static final Set<String> SCRIPTS = Collections.unmodifiableSet(new HashSet<>(
        Arrays.asList("status", "config", "playback", "control", "apply", "confirm", "compat", "report")));
    private BridgeProtocol() {}

    static String readFrame(DataInputStream input, int limit) throws IOException {
        int length = input.readInt();
        if (length <= 0 || length > limit) throw new IOException("Invalid bridge frame length");
        byte[] bytes = new byte[length]; input.readFully(bytes);
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
    }
    static void writeFrame(DataOutputStream output, String text, int limit) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0 || bytes.length > limit) throw new IOException("Bridge response exceeds limit");
        output.writeInt(bytes.length); output.write(bytes); output.flush();
    }
    static List<String> command(String module, String script, List<String> args, int timeout) {
        if (!SCRIPTS.contains(script)) throw new IllegalArgumentException("Unsupported bridge command");
        if (timeout < 1 || timeout > 180) throw new IllegalArgumentException("Command timeout must be 1..180 seconds");
        if (args == null || args.size() > MAX_ARGS) throw new IllegalArgumentException("Too many command arguments");
        List<String> command = new ArrayList<>(Arrays.asList(BUSYBOX, "sh", module + "/" + script + ".sh"));
        for (String arg : args) {
            if (arg == null || arg.indexOf('\0') >= 0 || arg.getBytes(StandardCharsets.UTF_8).length > MAX_ARG_BYTES)
                throw new IllegalArgumentException("Invalid bridge command argument");
            command.add(arg);
        }
        return command;
    }
    static String processStart(String stat) throws IOException {
        int end = stat.lastIndexOf(") ");
        if (end < 0) throw new IOException("Invalid process identity");
        String[] fields = stat.substring(end + 2).trim().split(" +");
        if (fields.length < 20 || fields[0].equals("Z") || fields[0].equals("X") || !fields[19].matches("[1-9][0-9]*"))
            throw new IOException("Process identity is unavailable");
        return fields[19];
    }
}
