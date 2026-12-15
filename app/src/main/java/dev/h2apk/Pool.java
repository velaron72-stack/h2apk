package dev.h2apk;

import java.util.List;

final class Pool {
    private Pool() {
    }

    static byte[] build(List<String> strings) {
        int count = strings.size();
        Bin data = new Bin();
        Bin offsets = new Bin();
        for (String s : strings) {
            offsets.u32(data.size());
            int len = s.length();
            if (len > 0x7fff) {
                data.u16(0x8000 | (len >>> 16));
            }
            data.u16(len & 0xffff);
            for (int i = 0; i < len; i++) {
                data.u16(s.charAt(i));
            }
            data.u16(0);
        }
        data.pad(4);
        int stringsStart = 28 + 4 * count;
        Bin out = new Bin();
        out.u16(0x0001).u16(28).u32(stringsStart + data.size());
        out.u32(count).u32(0).u32(0).u32(stringsStart).u32(0);
        out.bytes(offsets.toBytes());
        out.bytes(data.toBytes());
        return out.toBytes();
    }
}
