// SPDX-License-Identifier: GPL-2.0-only
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Rewrites a zip so stored entries start 4-byte aligned (16 KiB for .so files), copying all data untouched. */
public final class AhalleZipAlign {
    public static void main(String[] a) throws Exception {
        ByteBuffer in = ByteBuffer.wrap(Files.readAllBytes(Paths.get(a[0]))).order(ByteOrder.LITTLE_ENDIAN);
        int eocd = in.limit() - 22;
        while (in.getInt(eocd) != 0x06054b50) eocd--;
        int count = in.getShort(eocd + 10) & 0xFFFF, cdOff = in.getInt(eocd + 16);
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.limit() + 65536);
        ByteArrayOutputStream cd = new ByteArrayOutputStream();
        int p = cdOff;
        for (int i = 0; i < count; i++) {
            if (in.getInt(p) != 0x02014b50) throw new IOException("bad central directory");
            int method = in.getShort(p + 10) & 0xFFFF, csize = in.getInt(p + 20);
            int nlen = in.getShort(p + 28) & 0xFFFF, xlen = in.getShort(p + 30) & 0xFFFF, clen = in.getShort(p + 32) & 0xFFFF;
            int lho = in.getInt(p + 42);
            String name = new String(in.array(), p + 46, nlen, "UTF-8");
            int lnlen = in.getShort(lho + 26) & 0xFFFF, lxlen = in.getShort(lho + 28) & 0xFFFF;
            byte[] extra = Arrays.copyOfRange(in.array(), lho + 30 + lnlen, lho + 30 + lnlen + lxlen);
            int flags = in.getShort(lho + 6) & 0xFFFF;
            int newOff = out.size();
            if (method == 0) {
                int align = name.endsWith(".so") ? 16384 : 4;
                int dataStart = newOff + 30 + lnlen + extra.length;
                int pad = (align - dataStart % align) % align;
                if (pad != 0) extra = Arrays.copyOf(extra, extra.length + pad);
            }
            out.write(in.array(), lho, 30 + lnlen);
            byte[] h = out.toByteArray();
            // patch the extra length in the header just written
            int hs = newOff + 28;
            h[hs] = (byte) extra.length; h[hs + 1] = (byte) (extra.length >> 8);
            out.reset(); out.write(h);
            out.write(extra);
            int dataAt = lho + 30 + lnlen + lxlen, tail = 0;
            if ((flags & 8) != 0) tail = in.getInt(dataAt + csize) == 0x08074b50 ? 16 : 12;
            out.write(in.array(), dataAt, csize + tail);
            byte[] c = Arrays.copyOfRange(in.array(), p, p + 46 + nlen + xlen + clen);
            c[42] = (byte) newOff; c[43] = (byte) (newOff >> 8); c[44] = (byte) (newOff >> 16); c[45] = (byte) (newOff >> 24);
            cd.write(c);
            p += 46 + nlen + xlen + clen;
        }
        int newCd = out.size();
        out.write(cd.toByteArray());
        byte[] e = Arrays.copyOfRange(in.array(), eocd, in.limit());
        ByteBuffer eb = ByteBuffer.wrap(e).order(ByteOrder.LITTLE_ENDIAN);
        eb.putInt(12, cd.size()); eb.putInt(16, newCd);
        out.write(e);
        Files.write(Paths.get(a[1]), out.toByteArray());
        System.out.println("aligned " + count + " entries");
    }
}
