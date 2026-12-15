package dev.h2apk;

import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

final class Zip {
    private final Bin body = new Bin();
    private final Bin cd = new Bin();
    private final Journal j;
    private int count;

    Zip() {
        this(Journal.NONE);
    }

    Zip(Journal j) {
        this.j = j;
    }

    void add(String name, byte[] data, boolean aligned) {
        byte[] nm = name.getBytes(StandardCharsets.UTF_8);
        CRC32 crc = new CRC32();
        crc.update(data, 0, data.length);
        byte[] comp = data;
        int method = 0;
        if (!aligned && data.length > 0) {
            byte[] d = deflate(data);
            if (d.length < data.length) {
                comp = d;
                method = 8;
            }
        }
        int off = body.size();
        int extra = 0;
        if (aligned) {
            int need = (4 - ((off + 30 + nm.length) & 3)) & 3;
            extra = need == 0 ? 0 : need + 4;
        }
        int needed = method == 8 ? 20 : 10;
        body.u32(0x04034b50L).u16(needed).u16(0).u16(method).u16(0).u16(0x5021);
        body.u32(crc.getValue()).u32(comp.length).u32(data.length).u16(nm.length).u16(extra);
        body.bytes(nm);
        if (extra > 0) {
            body.u16(0xd935).u16(extra - 4);
            for (int i = 0; i < extra - 4; i++) {
                body.u8(0);
            }
        }
        int dataOff = body.size();
        body.bytes(comp);
        j.f("zip", "запись #%d %s: %s, %d -> %d байт%s, CRC32 %08x",
                count + 1, name, method == 8 ? "deflate(9)" : "stored", data.length, comp.length,
                method == 8 ? String.format(java.util.Locale.ROOT, " (%.1f%%)", 100.0 * comp.length / Math.max(1, data.length)) : "",
                crc.getValue());
        j.f("zip", "  локальный заголовок на смещении %d, имя %d байт, extra %d байт%s, данные на смещении %d (mod 4 = %d)",
                off, nm.length, extra, aligned ? " (выравнивание по 4 для mmap)" : "", dataOff, dataOff % 4);
        cd.u32(0x02014b50L).u16(20).u16(needed).u16(0).u16(method).u16(0).u16(0x5021);
        cd.u32(crc.getValue()).u32(comp.length).u32(data.length).u16(nm.length);
        cd.u16(0).u16(0).u16(0).u16(0).u32(0).u32(off);
        cd.bytes(nm);
        count++;
    }

    private static byte[] deflate(byte[] data) {
        byte[] best = null;
        for (int strategy : new int[] {Deflater.DEFAULT_STRATEGY, Deflater.FILTERED}) {
            Deflater d = new Deflater(9, true);
            d.setStrategy(strategy);
            d.setInput(data);
            d.finish();
            Bin out = new Bin();
            byte[] buf = new byte[8192];
            while (!d.finished()) {
                int n = d.deflate(buf);
                out.bytes(buf, 0, n);
            }
            d.end();
            if (best == null || out.size() < best.length) {
                best = out.toBytes();
            }
        }
        return best;
    }

    byte[] body() {
        return body.toBytes();
    }

    byte[] cd() {
        return cd.toBytes();
    }

    int count() {
        return count;
    }

    static byte[] eocd(int count, int cdSize, int cdOffset) {
        return new Bin().u32(0x06054b50L).u16(0).u16(0).u16(count).u16(count)
                .u32(cdSize).u32(cdOffset).u16(0).toBytes();
    }
}
