package dev.h2apk;

import java.util.Arrays;
import java.util.Collections;

final class Arsc {
    static final int ICON_ID = 0x7f010000;

    private Arsc() {
    }

    static final int DEFAULT_DENSITY = 480;

    static byte[] build(String iconPath) {
        return build(iconPath, DEFAULT_DENSITY, Journal.NONE);
    }

    static byte[] build(String iconPath, Journal j) {
        return build(iconPath, DEFAULT_DENSITY, j);
    }

    static byte[] build(String iconPath, int density, Journal j) {
        byte[] values = Pool.build(Collections.singletonList(iconPath));
        byte[] types = Pool.build(Collections.singletonList("drawable"));
        byte[] keys = Pool.build(Collections.singletonList("i"));

        Bin spec = new Bin();
        spec.u16(0x0202).u16(16).u32(20).u8(1).u8(0).u16(0).u32(1).u32(0);

        Bin type = new Bin();
        type.u16(0x0201).u16(48).u32(68).u8(1).u8(0).u16(0).u32(1).u32(52);
        type.u32(28).u32(0).u32(0).u16(0).u16(density).u32(0).u32(0).u32(0);
        type.u32(0);
        type.u16(8).u16(0).u32(0);
        type.u16(8).u8(0).u8(0x03).u32(0);

        Bin pkg = new Bin();
        int size = 288 + types.length + keys.length + spec.size() + type.size();
        pkg.u16(0x0200).u16(288).u32(size).u32(0x7f);
        char[] name = new char[128];
        Arrays.fill(name, '\0');
        name[0] = 'p';
        for (char c : name) {
            pkg.u16(c);
        }
        pkg.u32(288).u32(1).u32(288L + types.length).u32(1).u32(0);
        pkg.bytes(types).bytes(keys).bytes(spec.toBytes()).bytes(type.toBytes());

        Bin out = new Bin();
        out.u16(0x0002).u16(12).u32(12L + values.length + pkg.size()).u32(1);
        out.bytes(values).bytes(pkg.toBytes());
        byte[] res = out.toBytes();
        j.f("arsc", "глобальный пул значений: 1 строка \"%s\", %d байт", iconPath, values.length);
        j.f("arsc", "пакет id=0x7f имя=\"p\": заголовок 288 байт, пул типов [drawable] %d байт, пул ключей [i] %d байт",
                types.length, keys.length);
        j.f("arsc", "TYPE_SPEC id=1 записей=1: %d байт; TYPE id=1 (drawable) конфиг density=%d: %d байт", spec.size(), density, type.size());
        j.f("arsc", "ресурс 0x%08x = drawable/i -> %s (плотность %d dpi, строка из пула значений #0)", ICON_ID, iconPath, density);
        j.f("arsc", "итого resources.arsc: %d байт", res.length);
        return res;
    }
}
