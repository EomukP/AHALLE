// SPDX-License-Identifier: GPL-2.0-only
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Applies the reviewed smali edits (tools/ahalle/recipe.py apk_recipe) to an apktool-decoded folder.
 * A class identical to the reference gets the reviewed line numbers; any other build must find every
 * edit again through its hashed context, exactly like porting.relocate_edits.
 *
 * usage: AhallePatch DECODED_DIR APK_RECIPE.json [REPORT.json]
 */
public final class AhallePatch {
    static final Pattern LINE_DIRECTIVE = Pattern.compile("^(\\s*\\.line )\\d+");

    static String sha(byte[] b) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x));
        return s.toString();
    }

    static String lineKey(String line) throws Exception {
        String t = line;
        while (t.endsWith("\n") || t.endsWith("\r")) t = t.substring(0, t.length() - 1);
        t = LINE_DIRECTIVE.matcher(t).replaceFirst("$1#");
        return sha(t.getBytes(StandardCharsets.UTF_8));
    }

    static String windowKey(String[] keys, int from, int n) throws Exception {
        StringBuilder s = new StringBuilder();
        for (int i = from; i < from + n; i++) s.append(keys[i]);
        return sha(s.toString().getBytes(StandardCharsets.US_ASCII));
    }

    @SuppressWarnings("unchecked")
    static int relocate(String[] keys, Map<String, Object> edit, String what) throws Exception {
        int start = ((Number) edit.get("line")).intValue();
        for (Object o : (List<Object>) edit.get("ctx")) {
            Map<String, Object> c = (Map<String, Object>) o;
            int back = ((Number) c.get("back")).intValue(), n = ((Number) c.get("n")).intValue();
            List<Integer> hits = new ArrayList<>();
            for (int i = 0; i + n <= keys.length; i++)
                if (windowKey(keys, i, n).equals(c.get("sha"))) hits.add(i);
            if (hits.size() == 1) return hits.get(0) + back;
            if (hits.isEmpty()) throw new IllegalStateException(what + ": code around line " + start + " changed; manual analysis needed");
        }
        throw new IllegalStateException(what + ": code around line " + start + " is not unique");
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] a) throws Exception {
        Path dir = Paths.get(a[0]);
        Map<String, Object> root = (Map<String, Object>) Json.parse(new String(Files.readAllBytes(Paths.get(a[1])), StandardCharsets.UTF_8));
        StringBuilder report = new StringBuilder("{\n");
        for (Object f : (List<Object>) root.get("files")) {
            Map<String, Object> m = (Map<String, Object>) f;
            String what = "APK " + m.get("path");
            Path p = dir.resolve((String) m.get("path"));
            if (!Files.isRegularFile(p)) throw new IllegalStateException(what + " no longer exists");
            String text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8).replace("\r\n", "\n");
            String before = sha(text.getBytes(StandardCharsets.UTF_8));
            boolean same = before.equals(m.get("before_sha256"));
            List<String> lines = new ArrayList<>(Arrays.asList(text.split("(?<=\n)")));
            String[] keys = new String[lines.size()];
            if (!same) for (int i = 0; i < keys.length; i++) keys[i] = lineKey(lines.get(i));
            List<Object> edits = (List<Object>) m.get("edits");
            int[] at = new int[edits.size()];
            for (int i = 0; i < at.length; i++) {
                Map<String, Object> e = (Map<String, Object>) edits.get(i);
                at[i] = same ? ((Number) e.get("line")).intValue() : relocate(keys, e, what);
            }
            for (int i = edits.size() - 1; i >= 0; i--) {
                Map<String, Object> e = (Map<String, Object>) edits.get(i);
                int del = ((Number) e.get("delete")).intValue();
                String ins = (String) e.get("insert");
                lines.subList(at[i], at[i] + del).clear();
                if (!ins.isEmpty()) lines.addAll(at[i], Arrays.asList(ins.split("(?<=\n)")));
            }
            String out = String.join("", lines);
            String after = sha(out.getBytes(StandardCharsets.UTF_8));
            if (same && !after.equals(m.get("after_sha256"))) throw new IllegalStateException(what + ": patched class differs from the reviewed output");
            Files.write(p, out.getBytes(StandardCharsets.UTF_8));
            report.append(" \"").append(m.get("path")).append("\": {\"before\": \"").append(before).append("\", \"after\": \"").append(after).append("\", \"lines\": ").append(Arrays.toString(at)).append("},\n");
            System.out.println("patched " + m.get("path") + (same ? " (reviewed lines)" : " (relocated)"));
        }
        if (report.length() > 3) report.setLength(report.length() - 2);
        report.append("\n}\n");
        if (a.length > 2) Files.write(Paths.get(a[2]), report.toString().getBytes(StandardCharsets.UTF_8));
    }
}
