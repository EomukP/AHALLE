// SPDX-License-Identifier: GPL-2.0-only
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * Finds the patch addresses of one firmware by following a recipe (tools/ahalle/recipe.py).
 * It is a port of tools/ahalle/porting.py's Mapper; every step has the same rule: an address is
 * accepted only if the masked instructions match, and anything ambiguous stops that item.
 *
 * usage: AhalleLocate --recipe R.json --jni LIB --hal LIB --xz "cmd|arg" [--out OUT.json]
 */
public final class AhalleLocate {
    static final class Fail extends Exception {
        Fail(String m) { super(m); }
    }

    // ---- ELF image -----------------------------------------------------------------------
    static final class Image {
        final String name;
        final byte[] raw;
        final ByteBuffer buf;
        final List<long[]> loads = new ArrayList<>();      // vaddr, offset, filesz, memsz, flags
        final List<long[]> execs = new ArrayList<>();
        long pltAddr, pltSize;
        final List<long[]> functionRows = new ArrayList<>();   // start, size, nameIndex
        final List<String> names = new ArrayList<>();
        long[] starts;
        long[][] functions;
        final Map<String, Set<Long>> got = new HashMap<>();
        final Map<String, Set<List<Long>>> byName = new HashMap<>();

        Image(String name, byte[] raw, String[] xz) throws Exception {
            this.name = name;
            this.raw = raw;
            buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            if (buf.getInt(0) != 0x464c457f || raw[4] != 2) throw new Fail(name + ": not a 64-bit ELF");
            long phoff = buf.getLong(32), shoff = buf.getLong(40);
            int phentsize = buf.getShort(54) & 0xFFFF, phnum = buf.getShort(56) & 0xFFFF;
            int shentsize = buf.getShort(58) & 0xFFFF, shnum = buf.getShort(60) & 0xFFFF, shstrndx = buf.getShort(62) & 0xFFFF;
            for (int i = 0; i < phnum; i++) {
                int p = (int) (phoff + (long) i * phentsize);
                if (buf.getInt(p) == 1) {
                    long[] l = {buf.getLong(p + 16), buf.getLong(p + 8), buf.getLong(p + 32), buf.getLong(p + 40), buf.getInt(p + 4) & 0xFFFFFFFFL};
                    loads.add(l);
                    if ((l[4] & 1) != 0) execs.add(l);
                }
            }
            Sections s = new Sections(buf, shoff, shentsize, shnum, shstrndx);
            int plt = s.find(".plt");
            if (plt >= 0) { pltAddr = s.addr(plt); pltSize = s.size(plt); }
            Set<String> seen = new HashSet<>();
            List<long[]> rows = new ArrayList<>();
            collect(s, buf, rows, seen);
            int dbg = s.find(".gnu_debugdata");
            if (dbg >= 0) {
                byte[] packed = Arrays.copyOfRange(raw, (int) s.offset(dbg), (int) (s.offset(dbg) + s.size(dbg)));
                byte[] elf = runXz(xz, packed);
                ByteBuffer b2 = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN);
                Sections s2 = new Sections(b2, b2.getLong(40), b2.getShort(58) & 0xFFFF, b2.getShort(60) & 0xFFFF, b2.getShort(62) & 0xFFFF);
                collect(s2, b2, rows, seen);
            }
            // sorted by (start, size, name) like the Python tuples
            rows.sort((x, y) -> {
                if (x[0] != y[0]) return Long.compare(x[0], y[0]);
                if (x[1] != y[1]) return Long.compare(x[1], y[1]);
                return names.get((int) x[2]).compareTo(names.get((int) y[2]));
            });
            functions = rows.toArray(new long[0][]);
            starts = new long[functions.length];
            for (int i = 0; i < functions.length; i++) {
                starts[i] = functions[i][0];
                byName.computeIfAbsent(names.get((int) functions[i][2]), k -> new HashSet<>()).add(Arrays.asList(functions[i][0], functions[i][1]));
            }
            // relocations (RELA) with a symbol
            for (int i = 0; i < shnum; i++) {
                if (s.type(i) != 4) continue;
                int link = s.link(i);
                long off = s.offset(i), size = s.size(i);
                long symOff = s.offset(link), strOff = s.offset(s.link(link));
                for (long q = off; q + 24 <= off + size; q += 24) {
                    long info = buf.getLong((int) q + 8);
                    int sym = (int) (info >>> 32);
                    if (sym == 0) continue;
                    int nameOff = buf.getInt((int) (symOff + 24L * sym));
                    String n = cstr(raw, (int) (strOff + nameOff));
                    if (!n.isEmpty()) got.computeIfAbsent(n, k -> new TreeSet<>()).add(buf.getLong((int) q));
                }
            }
        }

        private void collect(Sections s, ByteBuffer b, List<long[]> rows, Set<String> seen) {
            for (String sec : new String[] {".symtab", ".dynsym"}) {
                int i = s.find(sec);
                if (i < 0) continue;
                long off = s.offset(i), size = s.size(i), strOff = s.offset(s.link(i));
                for (long q = off; q + 24 <= off + size; q += 24) {
                    int info = b.get((int) q + 4) & 0xFF;
                    long value = b.getLong((int) q + 8), sz = b.getLong((int) q + 16);
                    if ((info & 0xF) != 2 || value == 0) continue;
                    String n = cstr(b.array(), (int) (strOff + b.getInt((int) q)));
                    if (n.isEmpty()) continue;
                    String key = (value & ~1L) + ":" + sz + ":" + n;
                    if (!seen.add(key)) continue;
                    names.add(n);
                    rows.add(new long[] {value & ~1L, sz, names.size() - 1});
                }
            }
        }

        long maxVaddr() {
            long m = 0;
            for (long[] l : loads) m = Math.max(m, l[0] + l[3]);
            return m;
        }

        int word(long addr) throws Fail {
            for (long[] l : loads)
                if (l[0] <= addr && addr + 4 <= l[0] + l[2]) return buf.getInt((int) (l[1] + addr - l[0]));
            throw new Fail(name + ": 0x" + Long.toHexString(addr) + " is not file-backed");
        }

        int[] words(long addr, int count) throws Fail {
            int[] w = new int[count];
            for (int i = 0; i < count; i++) w[i] = word(addr + 4L * i);
            return w;
        }

        /** [start, size, nameIndex] of the function containing addr, or null. */
        long[] containing(long addr) {
            int i = Arrays.binarySearch(starts, addr);
            if (i < 0) i = -i - 2; else while (i + 1 < starts.length && starts[i + 1] == addr) i++;
            while (i >= 0) {
                long[] f = functions[i];
                if (f[0] <= addr && addr < f[0] + Math.max(f[1], 4)) return f;
                if (f[0] + f[1] < addr - 0x100000) break;
                i--;
            }
            return null;
        }

        long[] unique(String n) {
            Set<List<Long>> f = byName.get(n);
            if (f == null || f.size() != 1) return null;
            List<Long> v = f.iterator().next();
            return new long[] {v.get(0), v.get(1)};
        }
    }

    static final class Sections {
        final ByteBuffer b;
        final long shoff;
        final int ent, num, strndx;
        Sections(ByteBuffer b, long shoff, int ent, int num, int strndx) { this.b = b; this.shoff = shoff; this.ent = ent; this.num = num; this.strndx = strndx; }
        int p(int i) { return (int) (shoff + (long) i * ent); }
        int type(int i) { return b.getInt(p(i) + 4); }
        long addr(int i) { return b.getLong(p(i) + 16); }
        long offset(int i) { return b.getLong(p(i) + 24); }
        long size(int i) { return b.getLong(p(i) + 32); }
        int link(int i) { return b.getInt(p(i) + 40); }
        int find(String name) {
            long strOff = offset(strndx);
            for (int i = 0; i < num; i++)
                if (cstr(b.array(), (int) (strOff + b.getInt(p(i)))).equals(name)) return i;
            return -1;
        }
    }

    static String cstr(byte[] a, int off) {
        int e = off;
        while (e < a.length && a[e] != 0) e++;
        return new String(a, off, e - off, StandardCharsets.ISO_8859_1);
    }

    static byte[] runXz(String[] cmd, byte[] in) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(false).start();
        Thread t = new Thread(() -> { try (OutputStream o = p.getOutputStream()) { o.write(in); } catch (IOException ignored) { } });
        t.start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[1 << 16];
        int n;
        try (InputStream i = p.getInputStream()) { while ((n = i.read(b)) > 0) out.write(b, 0, n); }
        t.join();
        if (p.waitFor() != 0) throw new Fail("xz decoding failed");
        return out.toByteArray();
    }

    // ---- instruction helpers (porting.py) -------------------------------------------------
    static long sext(long v, int bits) { return (v & (1L << (bits - 1))) != 0 ? v - (1L << bits) : v; }
    static boolean isAdrp(int w) { return (w & 0x9F000000) == 0x90000000; }
    static long adrpTarget(int w, long pc) {
        long imm = (((w >>> 5) & 0x7FFFF) << 2) | ((w >>> 29) & 3);
        return (pc & ~0xFFFL) + (sext(imm, 21) << 12);
    }
    /** {base register, byte offset} or null. */
    static long[] low12(int w) {
        if ((w & 0xFF800000) == 0x91000000) {
            long imm = (w >>> 10) & 0xFFF;
            return new long[] {(w >>> 5) & 31, ((w >>> 22) & 1) != 0 ? imm << 12 : imm};
        }
        if ((w & 0x3B000000) == 0x39000000 && ((w >>> 26) & 1) == 0)
            return new long[] {(w >>> 5) & 31, (long) ((w >>> 10) & 0xFFF) << (w >>> 30)};
        return null;
    }
    static Long branchTarget(int w, long pc) {
        if ((w & 0x7C000000) == 0x14000000) return pc + (sext(w & 0x3FFFFFF, 26) << 2);
        return null;
    }
    static int[] normalize(int[] words) {
        int[] out = new int[words.length];
        Set<Integer> adrpRegs = new HashSet<>();
        for (int i = 0; i < words.length; i++) {
            int w = words[i];
            if (isAdrp(w)) { adrpRegs.add(w & 31); out[i] = w & 0x9F00001F; }
            else if ((w & 0x9F000000) == 0x10000000) out[i] = w & 0x9F00001F;
            else if ((w & 0x7C000000) == 0x14000000) out[i] = w & 0xFC000000;
            else if ((w & 0xFF000010) == 0x54000000) out[i] = w & 0xFF00001F;
            else if ((w & 0x7E000000) == 0x34000000) out[i] = w & 0xFF00001F;
            else if ((w & 0x7E000000) == 0x36000000) out[i] = w & 0xFFF8001F;
            else if ((w & 0x3B000000) == 0x18000000) out[i] = w & 0xFF00001F;
            else if ((w & 0xFF8003FF) == 0xD10003FF) out[i] = w & ~(0xFFF << 10);
            else if ((w & 0xFF8003E0) == 0x910003E0) out[i] = w & ~(0xFFF << 10);
            else if ((w & 0x3E000000) == 0x28000000 && ((w >>> 5) & 31) == 31) out[i] = w & ~(0x7F << 15);
            else {
                long[] use = low12(w);
                out[i] = (use != null && adrpRegs.contains((int) use[0])) ? (w & ~(0xFFF << 10)) : w;
            }
        }
        return out;
    }
    static String digest(int[] words) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(words.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int w : words) b.putInt(w);
        StringBuilder s = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(b.array())) s.append(String.format("%02x", x));
        return s.toString();
    }

    // ---- mapper ---------------------------------------------------------------------------
    final Image jni, hal;
    Image cur;

    AhalleLocate(Image jni, Image hal) { this.jni = jni; this.hal = hal; }

    @SuppressWarnings("unchecked")
    boolean windowMatches(Image img, long addr, Map<String, Object> win) {
        try {
            List<Object> alts = (List<Object>) win.get("alt");
            if (alts != null) {
                Map<String, Object> own = new HashMap<>(win);
                own.remove("alt");
                if (windowMatches(img, addr, own)) return true;
                for (Object alt : alts) if (windowMatches(img, addr, (Map<String, Object>) alt)) return true;
                return false;
            }
            int n = ((Number) win.get("n")).intValue();
            int[] w = img.words(addr, n);
            if (!digest(normalize(w)).equals(win.get("mask"))) return false;
            List<Object> want = (List<Object>) win.get("bl");
            List<Object> have = new ArrayList<>();
            for (int i = 0; i < w.length; i++) {
                if ((w[i] & 0xFC000000) == 0x94000000) {
                    long[] f = img.containing(branchTarget(w[i], addr + 4L * i));
                    have.add(f == null ? null : img.names.get((int) f[2]));
                }
            }
            return want.equals(have);
        } catch (Fail e) {
            return false;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    long pltSlot(Image img, long addr) {
        try {
            int w1 = img.word(addr), w2 = img.word(addr + 4);
            long[] use = low12(w2);
            if (!isAdrp(w1) || (w1 & 31) != 16 || use == null || use[0] != 16) return -1;
            return adrpTarget(w1, addr) + use[1];
        } catch (Fail e) {
            return -1;
        }
    }

    @SuppressWarnings("unchecked")
    long code(Image img, Map<String, Object> item, String what) throws Fail {
        String k = (String) item.get("k");
        if (k.equals("plt")) {
            Set<Long> slots = img.got.get((String) item.get("got"));
            if (slots == null || slots.size() != 1) throw new Fail(what + ": import " + item.get("got") + " missing or ambiguous");
            long wanted = slots.iterator().next();
            List<Long> found = new ArrayList<>();
            for (long at = img.pltAddr; at < img.pltAddr + img.pltSize - 4; at += 4)
                if (pltSlot(img, at) == wanted) found.add(at);
            if (found.size() != 1) throw new Fail(what + ": PLT stub for " + item.get("got") + " not unique");
            return found.get(0);
        }
        if (k.equals("callee")) {
            Map<Long, Integer> results = new LinkedHashMap<>();
            int total = 0;
            for (Object o : (List<Object>) item.get("sites")) {
                long mapped;
                try { mapped = code(img, (Map<String, Object>) o, what + " call site"); } catch (Fail e) { continue; }
                Long target = branchTarget(img.word(mapped), mapped);
                if (target != null) {
                    results.merge(target, 1, Integer::sum);
                    total++;
                    if (total >= 3) break;
                }
            }
            if (results.isEmpty()) throw new Fail(what + ": reference has no function symbol");
            if (results.size() != 1) throw new Fail(what + ": call sites disagree");
            long target = results.keySet().iterator().next();
            if (!windowMatches(img, target, (Map<String, Object>) item.get("body"))) throw new Fail(what + ": callee body at 0x" + Long.toHexString(target) + " differs");
            return target;
        }
        // symbol + offset
        String name = (String) item.get("name");
        long[] tgt = img.unique(name);
        if (tgt == null) throw new Fail(what + ": function '" + name + "' is missing or ambiguous");
        long nstart = tgt[0], nsize = tgt[1], offset = ((Number) item.get("off")).longValue();
        Map<String, Object> win = (Map<String, Object>) item.get("win");
        int n = ((Number) win.get("n")).intValue();
        long candidate = nstart + offset;
        if (offset < Math.max(nsize, 4) && windowMatches(img, candidate, win)) return candidate;
        List<Long> found = new ArrayList<>();
        for (long o = 0; o < Math.max(nsize - 4L * n + 4, 4); o += 4)
            if (windowMatches(img, nstart + o, win)) found.add(nstart + o);
        if (found.size() == 1) return found.get(0);
        throw new Fail(what + ": " + name + "+0x" + Long.toHexString(offset) + " changed (" + found.size() + " matches); manual analysis needed");
    }

    @SuppressWarnings("unchecked")
    long locate(Image img, Map<String, Object> item, String what) throws Fail {
        String k = (String) item.get("k");
        if (k == null) throw new Fail(what + ": part of a dispatch region");
        switch (k) {
            case "got": {
                Set<Long> slots = img.got.get((String) item.get("name"));
                if (slots == null || slots.size() != 1) throw new Fail(what + ": relocation for " + item.get("name") + " missing or ambiguous");
                return slots.iterator().next();
            }
            case "region": {
                long mapped = code(img, (Map<String, Object>) item.get("at"), what);
                if (!windowMatches(img, mapped, (Map<String, Object>) item.get("win"))) throw new Fail(what + ": region no longer matches");
                return mapped;
            }
            case "data": {
                Map<Long, Integer> results = new LinkedHashMap<>();
                int total = 0;
                List<Object> refs = (List<Object>) item.get("refs");
                for (Object o : refs) {
                    Map<String, Object> r = (Map<String, Object>) o;
                    long nAdrp;
                    try { nAdrp = code(img, (Map<String, Object>) r.get("at"), what + " reference"); } catch (Fail e) { continue; }
                    long nUse = nAdrp + ((Number) r.get("delta")).longValue();
                    int w1 = img.word(nAdrp), w2 = img.word(nUse);
                    long[] use = low12(w2);
                    if (!isAdrp(w1) || use == null) continue;
                    long value = adrpTarget(w1, nAdrp) + use[1];
                    results.merge(value, 1, Integer::sum);
                    total++;
                    if (total >= 3) break;
                }
                if (results.size() != 1) throw new Fail(what + ": data could not be carried over");
                return results.keySet().iterator().next();
            }
            default:
                return code(img, item, what);
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object o) { return (Map<String, Object>) o; }

    public static void main(String[] a) throws Exception {
        Map<String, String> args = new HashMap<>();
        for (int i = 0; i + 1 < a.length; i += 2) args.put(a[i], a[i + 1]);
        String[] xz = args.get("--xz").split("\\|");
        Map<String, Object> recipe = asMap(Json.parse(new String(Files.readAllBytes(Paths.get(args.get("--recipe"))), StandardCharsets.UTF_8)));
        Image jni = new Image("libbluetooth_jni", Files.readAllBytes(Paths.get(args.get("--jni"))), xz);
        Image hal = new Image("vendor HAL", Files.readAllBytes(Paths.get(args.get("--hal"))), xz);
        AhalleLocate m = new AhalleLocate(jni, hal);
        Map<String, Object> items = asMap(recipe.get("items"));
        // First the region anchors, so dispatch parts can be placed relative to them.
        TreeMap<String, String> result = new TreeMap<>();
        Map<String, Long> regionAt = new HashMap<>();
        for (String key : new TreeSet<>(items.keySet())) {
            Map<String, Object> item = asMap(items.get(key));
            Image img = key.startsWith("hal.") ? hal : jni;
            try {
                if (item.containsKey("off") && !item.containsKey("k")) {
                    String region = key.substring(0, key.lastIndexOf('.')) + ".region";
                    Long g = regionAt.get(region);
                    if (g == null) {
                        if (!items.containsKey(region)) throw new Fail(key + ": region missing");
                        g = m.locate(jni, asMap(items.get(region)), region);
                        regionAt.put(region, g);
                    }
                    long at = g + ((Number) item.get("off")).longValue();
                    if (!m.windowMatches(jni, at, asMap(item.get("win")))) throw new Fail(key + ": branch targets moved apart");
                    result.put(key, "0x" + Long.toHexString(at));
                } else {
                    long v = m.locate(img, item, key);
                    if (key.endsWith(".region")) regionAt.put(key, v);
                    result.put(key, "0x" + Long.toHexString(v));
                }
            } catch (Fail e) {
                result.put(key, "ERROR: " + e.getMessage());
            }
        }
        StringBuilder sb = new StringBuilder("{\n");
        for (Map.Entry<String, String> e : result.entrySet())
            sb.append(" \"").append(e.getKey()).append("\": \"").append(e.getValue().replace("\"", "'")).append("\",\n");
        if (sb.length() > 3) sb.setLength(sb.length() - 2);
        sb.append("\n}\n");
        if (args.containsKey("--out")) Files.write(Paths.get(args.get("--out")), sb.toString().getBytes(StandardCharsets.UTF_8));
        else System.out.print(sb);
    }
}
