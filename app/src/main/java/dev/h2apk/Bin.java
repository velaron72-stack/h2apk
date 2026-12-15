package dev.h2apk;

import java.util.Arrays;

final class Bin {
    private byte[] b = new byte[256];
    private int n;

    int size() {
        return n;
    }

    private void ensure(int k) {
        if (n + k > b.length) {
            b = Arrays.copyOf(b, Math.max(b.length * 2, n + k));
        }
    }

    Bin u8(int v) {
        ensure(1);
        b[n++] = (byte) v;
        return this;
    }

    Bin u16(int v) {
        u8(v);
        u8(v >>> 8);
        return this;
    }

    Bin u32(long v) {
        u16((int) v);
        u16((int) (v >>> 16));
        return this;
    }

    Bin u64(long v) {
        u32(v & 0xffffffffL);
        u32(v >>> 32);
        return this;
    }

    Bin bytes(byte[] d) {
        return bytes(d, 0, d.length);
    }

    Bin bytes(byte[] d, int o, int l) {
        ensure(l);
        System.arraycopy(d, o, b, n, l);
        n += l;
        return this;
    }

    Bin pad(int align) {
        while (n % align != 0) {
            u8(0);
        }
        return this;
    }

    void put32(int pos, long v) {
        b[pos] = (byte) v;
        b[pos + 1] = (byte) (v >>> 8);
        b[pos + 2] = (byte) (v >>> 16);
        b[pos + 3] = (byte) (v >>> 24);
    }

    byte[] toBytes() {
        return Arrays.copyOf(b, n);
    }
}
