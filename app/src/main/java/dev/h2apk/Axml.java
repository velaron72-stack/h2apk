package dev.h2apk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class Axml {
    static final String NS = "http://schemas.android.com/apk/res/android";
    private static final int T_REF = 0x01;
    private static final int T_STR = 0x03;
    private static final int T_DEC = 0x10;
    private static final int T_HEX = 0x11;
    private static final int T_BOOL = 0x12;

    static final class A {
        final String name;
        final int id;
        final int type;
        final String str;
        final long num;

        private A(String name, int id, int type, String str, long num) {
            this.name = name;
            this.id = id;
            this.type = type;
            this.str = str;
            this.num = num;
        }

        static A str(String name, int id, String v) {
            return new A(name, id, T_STR, v, 0);
        }

        static A dec(String name, int id, long v) {
            return new A(name, id, T_DEC, null, v);
        }

        static A hex(String name, int id, long v) {
            return new A(name, id, T_HEX, null, v);
        }

        static A bool(String name, int id, boolean v) {
            return new A(name, id, T_BOOL, null, v ? 0xffffffffL : 0);
        }

        static A ref(String name, int id, long v) {
            return new A(name, id, T_REF, null, v);
        }

        String describe() {
            String idText = id != 0 ? String.format(java.util.Locale.ROOT, "android:%s (0x%08x)", name, id) : name;
            switch (type) {
                case T_STR:
                    return idText + " = string \"" + Journal.clip(str, 60) + "\"";
                case T_DEC:
                    return idText + " = int " + num;
                case T_HEX:
                    return idText + String.format(java.util.Locale.ROOT, " = hex 0x%x", num);
                case T_BOOL:
                    return idText + " = bool " + (num != 0);
                default:
                    return idText + String.format(java.util.Locale.ROOT, " = ref @0x%08x", num);
            }
        }
    }

    static final class E {
        final String name;
        final List<A> attrs = new ArrayList<>();
        final List<E> kids = new ArrayList<>();

        E(String name, A... a) {
            this.name = name;
            attrs.addAll(Arrays.asList(a));
        }

        E add(E k) {
            kids.add(k);
            return this;
        }
    }

    private final Map<String, Integer> index = new LinkedHashMap<>();
    private final Bin nodes = new Bin();

    private Axml() {
    }

    private int idx(String s) {
        Integer i = index.get(s);
        if (i == null) {
            i = index.size();
            index.put(s, i);
        }
        return i;
    }

    private void collect(E e, TreeMap<Integer, String> ids) {
        for (A a : e.attrs) {
            if (a.id != 0) {
                ids.put(a.id, a.name);
            }
        }
        for (E k : e.kids) {
            collect(k, ids);
        }
    }

    private void register(E e) {
        idx(e.name);
        for (A a : e.attrs) {
            idx(a.name);
            if (a.type == T_STR) {
                idx(a.str);
            }
        }
        for (E k : e.kids) {
            register(k);
        }
    }

    private void emit(E e, int depth, Journal j) {
        List<A> sorted = new ArrayList<>(e.attrs);
        sorted.sort(new Comparator<A>() {
            @Override
            public int compare(A x, A y) {
                if (x.id != y.id) {
                    return Integer.compare(x.id, y.id);
                }
                return x.name.compareTo(y.name);
            }
        });
        int n = sorted.size();
        StringBuilder pad = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            pad.append("  ");
        }
        j.f("axml", "%s<%s> смещение %d, атрибутов %d", pad, e.name, nodes.size(), n);
        for (A a : sorted) {
            j.f("axml", "%s    %s", pad, a.describe());
        }
        nodes.u16(0x0102).u16(16).u32(36 + 20L * n).u32(1).u32(-1);
        nodes.u32(-1).u32(idx(e.name));
        nodes.u16(20).u16(20).u16(n).u16(0).u16(0).u16(0);
        for (A a : sorted) {
            nodes.u32(a.id != 0 ? idx(NS) : -1L);
            nodes.u32(idx(a.name));
            nodes.u32(a.type == T_STR ? idx(a.str) : -1L);
            nodes.u16(8).u8(0).u8(a.type);
            nodes.u32(a.type == T_STR ? idx(a.str) : a.num);
        }
        for (E k : e.kids) {
            emit(k, depth + 1, j);
        }
        nodes.u16(0x0103).u16(16).u32(24).u32(1).u32(-1).u32(-1).u32(idx(e.name));
    }

    static byte[] build(E root) {
        return build(root, Journal.NONE);
    }

    static byte[] build(E root, Journal j) {
        Axml x = new Axml();
        TreeMap<Integer, String> ids = new TreeMap<>();
        x.collect(root, ids);
        j.f("axml", "карта ресурсов: %d системных атрибутов android:*", ids.size());
        for (java.util.Map.Entry<Integer, String> en : ids.entrySet()) {
            j.f("axml", "  0x%08x -> %s", en.getKey(), en.getValue());
        }
        for (String name : ids.values()) {
            x.idx(name);
        }
        x.idx("android");
        x.idx(NS);
        x.register(root);
        j.f("axml", "пул строк: %d шт. (первые %d — имена атрибутов с ресурсными id, порядок обязателен)",
                x.index.size(), ids.size());
        int i = 0;
        for (String s : x.index.keySet()) {
            j.f("axml", "  #%d \"%s\"", i++, Journal.clip(s, 70));
        }
        x.nodes.u16(0x0100).u16(16).u32(24).u32(1).u32(-1).u32(x.idx("android")).u32(x.idx(NS));
        j.f("axml", "узел START_NAMESPACE: префикс android -> %s", NS);
        x.emit(root, 0, j);
        x.nodes.u16(0x0101).u16(16).u32(24).u32(1).u32(-1).u32(x.idx("android")).u32(x.idx(NS));
        j.d("axml", "узел END_NAMESPACE");
        byte[] pool = Pool.build(new ArrayList<>(x.index.keySet()));
        Bin map = new Bin();
        map.u16(0x0180).u16(8).u32(8 + 4L * ids.size());
        for (Integer id : ids.keySet()) {
            map.u32(id);
        }
        byte[] nb = x.nodes.toBytes();
        Bin out = new Bin();
        out.u16(0x0003).u16(8).u32(8L + pool.length + map.size() + nb.length);
        out.bytes(pool).bytes(map.toBytes()).bytes(nb);
        byte[] res = out.toBytes();
        j.f("axml", "чанки: заголовок 8 + пул строк %d + карта ресурсов %d + узлы %d = %d байт (бинарный AXML, UTF-16)",
                pool.length, map.size(), nb.length, res.length);
        return res;
    }
}
