// SPDX-License-Identifier: GPL-2.0-only
import java.util.*;
/** Small JSON reader (objects, arrays, strings, numbers, true/false/null) so the tool has no dependency. */
final class Json {
    private final String s; private int i;
    private Json(String s) { this.s = s; }
    static Object parse(String s) { Json j = new Json(s); Object v = j.value(); j.ws(); return v; }
    private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
    private Object value() {
        ws(); char c = s.charAt(i);
        if (c == '{') { i++; Map<String, Object> m = new LinkedHashMap<>(); ws(); if (s.charAt(i) == '}') { i++; return m; }
            for (;;) { ws(); String k = str(); ws(); i++; m.put(k, value()); ws(); if (s.charAt(i++) == '}') return m; } }
        if (c == '[') { i++; List<Object> l = new ArrayList<>(); ws(); if (s.charAt(i) == ']') { i++; return l; }
            for (;;) { l.add(value()); ws(); if (s.charAt(i++) == ']') return l; } }
        if (c == '"') return str();
        int st = i; while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
        String t = s.substring(st, i);
        if (t.equals("true")) return true; if (t.equals("false")) return false; if (t.equals("null")) return null;
        return Long.parseLong(t);
    }
    private String str() {
        StringBuilder b = new StringBuilder(); i++;
        for (;;) { char c = s.charAt(i++); if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            c = s.charAt(i++);
            switch (c) { case 'n': b.append('\n'); break; case 't': b.append('\t'); break; case 'r': b.append('\r'); break;
                case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break; default: b.append(c); } }
    }
}
