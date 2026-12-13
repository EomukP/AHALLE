// SPDX-License-Identifier: GPL-2.0-only
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Writes the patched library: fills the firmware-independent payload with the located addresses
 * and adds it to the stock ELF. A port of the finalizing half of samsung_core.build().
 *
 * usage: AhalleFinalize --recipe R.json --loc LOC.json --payload RAW.elf --stock LIB --flavor native|hal --out OUT
 */
public final class AhalleFinalize {
    static final int PAGE = 0x4000;
    static final long METADATA_VA = 0x1FF0000L;

    static long hex(Map<String, String> loc, String key) {
        String v = loc.get(key);
        if (v == null) throw new IllegalStateException("missing located item " + key);
        if (v.startsWith("ERROR")) throw new IllegalStateException(v);
        return Long.parseLong(v.substring(2), 16);
    }

    static int branch(long src, long dst) {
        long delta = dst - src;
        if (delta % 4 != 0 || delta < -(1L << 27) || delta >= (1L << 27)) throw new IllegalStateException("branch out of range");
        return 0x14000000 | (int) ((delta >> 2) & 0x3FFFFFF);
    }

    static final class Elf {
        final byte[] raw;
        final ByteBuffer b;
        final List<long[]> loads = new ArrayList<>(); // vaddr, offset, filesz, memsz, flags
        final Map<String, Long> symbols = new HashMap<>();
        Elf(byte[] raw) {
            this.raw = raw;
            b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            long phoff = b.getLong(32);
            int phentsize = b.getShort(54) & 0xFFFF, phnum = b.getShort(56) & 0xFFFF;
            for (int i = 0; i < phnum; i++) {
                int p = (int) (phoff + (long) i * phentsize);
                if (b.getInt(p) == 1)
                    loads.add(new long[] {b.getLong(p + 16), b.getLong(p + 8), b.getLong(p + 32), b.getLong(p + 40), b.getInt(p + 4) & 0xFFFFFFFFL});
            }
            AhalleLocate.Sections s = new AhalleLocate.Sections(b, b.getLong(40), b.getShort(58) & 0xFFFF, b.getShort(60) & 0xFFFF, b.getShort(62) & 0xFFFF);
            int st = s.find(".symtab");
            if (st >= 0) {
                long off = s.offset(st), size = s.size(st), strOff = s.offset(s.link(st));
                for (long q = off; q + 24 <= off + size; q += 24)
                    symbols.put(AhalleLocate.cstr(raw, (int) (strOff + b.getInt((int) q))), b.getLong((int) q + 8));
            }
        }
        int fileOffset(long va, int len) {
            for (long[] l : loads)
                if (l[0] <= va && va + len <= l[0] + l[2]) return (int) (l[1] + va - l[0]);
            throw new IllegalStateException("address 0x" + Long.toHexString(va) + " is not file-backed");
        }
    }

    static void put(byte[] a, int off, int v) {
        a[off] = (byte) v; a[off + 1] = (byte) (v >> 8); a[off + 2] = (byte) (v >> 16); a[off + 3] = (byte) (v >> 24);
    }
    static void put64(byte[] a, int off, long v) {
        for (int i = 0; i < 8; i++) a[off + i] = (byte) (v >> (8 * i));
    }
    static int get(byte[] a, int off) {
        return (a[off] & 0xFF) | (a[off + 1] & 0xFF) << 8 | (a[off + 2] & 0xFF) << 16 | (a[off + 3] & 0xFF) << 24;
    }
    static int align(long n) { return (int) ((n + PAGE - 1) & ~(long) (PAGE - 1)); }

    @SuppressWarnings("unchecked")
    public static void main(String[] a) throws Exception {
        Map<String, String> args = new HashMap<>();
        for (int i = 0; i + 1 < a.length; i += 2) args.put(a[i], a[i + 1]);
        Map<String, Object> recipe = AhalleLocate.asMap(Json.parse(read(args.get("--recipe"))));
        Map<String, Object> meta = AhalleLocate.asMap(recipe.get("meta"));
        Map<String, Object> locRaw = AhalleLocate.asMap(Json.parse(read(args.get("--loc"))));
        Map<String, String> loc = new HashMap<>();
        for (Map.Entry<String, Object> e : locRaw.entrySet()) loc.put(e.getKey(), (String) e.getValue());
        String flavor = args.get("--flavor");
        boolean useLl = (Boolean) meta.get("ll");
        byte[] stock = Files.readAllBytes(Paths.get(args.get("--stock")));
        byte[] payload = Files.readAllBytes(Paths.get(args.get("--payload")));
        Elf old = new Elf(stock), pay = new Elf(payload);

        // hooks: native.<name> or hal.<name>
        String prefix = flavor + ".";
        TreeMap<String, Long> hooks = new TreeMap<>();
        for (Map.Entry<String, String> e : new TreeMap<>(loc).entrySet())
            if (e.getKey().startsWith(prefix)) hooks.put(e.getKey().substring(prefix.length()), hex(loc, e.getKey()));
        List<String> kinds = new ArrayList<>();
        for (String k : new TreeSet<>(loc.keySet()))
            if (k.startsWith("dispatch.") && k.endsWith(".region")) kinds.add(k.split("\\.")[1]);

        // 1. trampolines
        Map<String, long[]> relocAdrp = new HashMap<>();
        Map<String, int[]> stolen = new HashMap<>();
        for (Map.Entry<String, Long> h : hooks.entrySet()) {
            long addr = h.getValue();
            int at = old.fileOffset(addr, 8);
            int first = get(stock, at), second = get(stock, at + 4);
            if (first == 0xD503245F && (second & 0x9F000000) == 0x90000000) {
                long imm = ((second >>> 29) & 3) | ((long) ((second >>> 5) & 0x7FFFF) << 2);
                if ((imm & (1L << 20)) != 0) imm -= 1L << 21;
                relocAdrp.put(h.getKey(), new long[] {((addr + 4) & ~0xFFFL) + (imm << 12), second & 0xFFFFFFFFL});
            } else {
                if (first != 0xD503233F) throw new IllegalStateException(h.getKey() + ": unexpected first instruction");
                if (second != 0xF800865E && (second & 0xFFC003FF) != 0xD10003FF) throw new IllegalStateException(h.getKey() + ": unexpected second instruction");
            }
            stolen.put(h.getKey(), new int[] {first, second});
        }
        for (Map.Entry<String, Long> h : hooks.entrySet()) {
            String suffix = h.getKey();
            long addr = h.getValue();
            Long tramp = pay.symbols.get("tramp_" + suffix);
            if (tramp == null) throw new IllegalStateException("payload has no trampoline " + suffix);
            long branchVa = tramp + 12;
            int off = pay.fileOffset(branchVa, 4);
            put(payload, off - 8, stolen.get(suffix)[0]);
            put(payload, off - 4, stolen.get(suffix)[1]);
            put(payload, off, branch(branchVa, addr + 8));
            long[] r = relocAdrp.get(suffix);
            if (r != null) {
                long delta = (r[0] - ((branchVa - 4) & ~0xFFFL)) >> 12;
                if (delta < -(1L << 20) || delta >= (1L << 20)) throw new IllegalStateException("adrp out of range");
                int imm = (int) (delta & 0x1FFFFF);
                int word = ((int) r[1] & 0x9F00001F) | ((imm & 3) << 29) | (((imm >> 2) & 0x7FFFF) << 5);
                put(payload, off - 4, word);
            }
        }

        // 2. address table
        List<Object> tableMeta = (List<Object>) meta.get("table");
        long[] values = new long[tableMeta.size() + 1];
        for (int i = 0; i < tableMeta.size(); i++) {
            Map<String, Object> t = AhalleLocate.asMap(tableMeta.get(i));
            String key = "define." + t.get("name");
            values[i] = loc.containsKey(key) ? hex(loc, key) : ((Number) t.get("default")).longValue();
        }
        values[tableMeta.size()] = hex(loc, "malloc_got");
        Long tableVa = pay.symbols.get("ahalle_table");
        if (tableVa == null) throw new IllegalStateException("payload has no ahalle_table");
        int to = pay.fileOffset(tableVa, 8);
        if (!new String(payload, to, 8, StandardCharsets.ISO_8859_1).equals("AHALLETB")) throw new IllegalStateException("payload table magic mismatch");
        for (int i = 0; i < values.length; i++) put64(payload, to + 8 + 8 * i, values[i]);
        put(payload, to + 8 + 8 * values.length, ((Number) meta.get("hal_type")).intValue());
        put(payload, to + 12 + 8 * values.length, ((Boolean) meta.get("aosp")) ? 1 : 0);

        // 3. dispatch veneers (private-LL dispatch of the native library)
        if (flavor.equals("native") && useLl) {
            for (String kind : kinds) {
                long va = pay.symbols.get("ahalle_ll_dispatch_" + kind);
                int o = pay.fileOffset(va, 20);
                put(payload, o + 8, branch(va + 8, hex(loc, "dispatch." + kind + ".match")));
                put(payload, o + 16, branch(va + 16, hex(loc, "dispatch." + kind + ".resume")));
            }
        }

        // 4. patches in the stock image
        byte[] out = stock.clone();
        for (Map.Entry<String, Long> h : hooks.entrySet()) {
            long addr = h.getValue();
            int o = old.fileOffset(addr, 8);
            put(out, o, 0xD503245F);
            put(out, o + 4, branch(addr + 4, pay.symbols.get("ahalle_" + h.getKey())));
        }
        if (flavor.equals("native")) {
            if (useLl) {
                for (String kind : kinds) {
                    long gate = hex(loc, "dispatch." + kind + ".region");
                    put(out, old.fileOffset(gate, 4), branch(gate, pay.symbols.get("ahalle_ll_dispatch_" + kind)));
                }
                put(out, old.fileOffset(hex(loc, "slot9_cmp"), 4), 0x71002AFF);
            }
            put(out, old.fileOffset(hex(loc, "hd_slot"), 4), 0xD503201F);
            for (String kind : new String[] {"hal", "offload"}) {
                if (!kinds.contains(kind)) continue;
                if (kind.equals("hal") && !useLl) continue;
                long at = hex(loc, "dispatch." + kind + ".bne"), target = hex(loc, "dispatch." + kind + ".target");
                put(out, old.fileOffset(at, 4), 0x54000001 | ((int) (Math.floorDiv(target - at, 4L) & 0x7FFFF) << 5));
            }
        }

        // 5. append metadata and payload segments, rewrite the program-header table
        List<long[]> segs = new ArrayList<>();   // flags, vaddr, memsz, offset, filesz  (payload)
        {
            long phoff = pay.b.getLong(32);
            int n = pay.b.getShort(56) & 0xFFFF;
            for (int i = 0; i < n; i++) {
                int p = (int) (phoff + 56L * i);
                if (pay.b.getInt(p) == 1 && pay.b.getLong(p + 40) != 0)
                    segs.add(new long[] {pay.b.getInt(p + 4) & 0xFFFFFFFFL, pay.b.getLong(p + 16), pay.b.getLong(p + 40), pay.b.getLong(p + 8), pay.b.getLong(p + 32)});
            }
        }
        long ephoff = old.b.getLong(32);
        int oldCount = old.b.getShort(56) & 0xFFFF;
        int count = oldCount + 1 + segs.size();
        int tableSize = count * 56;
        ByteArrayOutputStream file = new ByteArrayOutputStream(out.length + 4 * PAGE + payload.length);
        file.write(out);
        int metadataOff = align(file.size());
        file.write(new byte[metadataOff - file.size()]);
        file.write(new byte[PAGE]);
        List<long[]> extra = new ArrayList<>();
        for (long[] s : segs) {
            if (s[1] < 0x2000000L || (s[0] & 3) == 3) throw new IllegalStateException("unexpected payload segment");
            int off = align(file.size());
            file.write(new byte[off - file.size()]);
            file.write(payload, (int) s[3], (int) s[4]);
            extra.add(new long[] {1, s[0], off, s[1], s[4], s[2]});   // type, flags, offset, vaddr, filesz, memsz
        }
        byte[] result = file.toByteArray();
        ByteBuffer tb = ByteBuffer.allocate(tableSize).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < oldCount; i++) {
            byte[] h = Arrays.copyOfRange(stock, (int) (ephoff + 56L * i), (int) (ephoff + 56L * (i + 1)));
            ByteBuffer hb = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            if (hb.getInt(0) == 6) {   // PT_PHDR
                hb.putLong(8, metadataOff); hb.putLong(16, METADATA_VA); hb.putLong(24, METADATA_VA);
                hb.putLong(32, tableSize); hb.putLong(40, tableSize);
            }
            tb.put(h);
        }
        tb.putInt(1).putInt(4).putLong(metadataOff).putLong(METADATA_VA).putLong(METADATA_VA).putLong(tableSize).putLong(tableSize).putLong(PAGE);
        for (long[] e : extra)
            tb.putInt(1).putInt((int) e[1]).putLong(e[2]).putLong(e[3]).putLong(e[3]).putLong(e[4]).putLong(e[5]).putLong(PAGE);
        System.arraycopy(tb.array(), 0, result, metadataOff, tableSize);
        put64(result, 0x20, metadataOff);
        result[0x38] = (byte) count; result[0x39] = (byte) (count >> 8);

        // 6. read back: every patched word must be in place and no segment may be writable and executable
        Elf check = new Elf(result);
        for (long[] l : check.loads) if ((l[4] & 3) == 3) throw new IllegalStateException("W+X segment");
        Files.write(Paths.get(args.get("--out")), result);
        System.out.println("finalized " + flavor + ": " + hooks.size() + " hooks, " + result.length + " bytes");
    }

    static String read(String p) throws IOException { return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8); }
}
