import hashlib
import struct
import sys
import zlib


def uleb(b, p):
    r = 0
    s = 0
    while True:
        x = b[p]
        p += 1
        r |= (x & 0x7F) << s
        s += 7
        if not x & 0x80:
            return r, p


def check(b):
    errs = []

    def err(m):
        errs.append(m)

    if b[:8] != b"dex\n035\0":
        err("magic")
    (chk,) = struct.unpack_from("<I", b, 8)
    if chk != zlib.adler32(b[12:]) & 0xFFFFFFFF:
        err("checksum")
    if b[12:32] != hashlib.sha1(b[32:]).digest():
        err("sha1")
    h = struct.unpack_from("<20I", b, 32)
    (file_size, header_size, endian, link_size, link_off, map_off,
     s_n, s_o, t_n, t_o, p_n, p_o, f_n, f_o, m_n, m_o, c_n, c_o, d_n, d_o) = h
    if file_size != len(b):
        err("file_size")
    if header_size != 0x70 or endian != 0x12345678:
        err("header")
    if link_size or link_off:
        err("link")
    if d_o + d_n != file_size:
        err("data range")
    for name, off in (("s", s_o), ("t", t_o), ("p", p_o), ("f", f_o), ("m", m_o), ("c", c_o), ("map", map_off)):
        if off % 4:
            err("align " + name)
    strs = []
    prev = None
    for i in range(s_n):
        (o,) = struct.unpack_from("<I", b, s_o + 4 * i)
        if not (d_o <= o < file_size):
            err("string off %d" % i)
            continue
        n, p = uleb(b, o)
        e = b.index(0, p)
        raw = b[p:e]
        txt = raw.decode("utf-8")
        if len(txt.encode("utf-16-le")) // 2 != n:
            err("string len %d" % i)
        key = txt.encode("utf-16-be")
        if prev is not None and not prev < key:
            err("string order %d" % i)
        prev = key
        strs.append(txt)
    types = []
    prev = -1
    for i in range(t_n):
        (si,) = struct.unpack_from("<I", b, t_o + 4 * i)
        if si >= s_n or si <= prev:
            err("type order %d" % i)
        prev = si
        types.append(si)
        d = strs[si]
        if not (len(d) == 1 and d in "VZBSCIJFD" or d.startswith("L") and d.endswith(";")):
            err("type desc " + d)

    def tlist(off):
        if off % 4:
            err("typelist align")
        (n,) = struct.unpack_from("<I", b, off)
        return struct.unpack_from("<%dH" % n, b, off + 4)

    prev = None
    for i in range(p_n):
        sh, rt, po = struct.unpack_from("<III", b, p_o + 12 * i)
        params = tlist(po) if po else ()
        key = (rt, params)
        if prev is not None and not prev < key:
            err("proto order %d" % i)
        prev = key
        if sh >= s_n or rt >= t_n or any(x >= t_n for x in params):
            err("proto idx")
            continue
        conv = lambda t: strs[types[t]] if len(strs[types[t]]) == 1 else "L"
        if strs[sh] != conv(rt) + "".join(conv(x) for x in params):
            err("shorty %d" % i)
    prev = None
    for i in range(f_n):
        c, t, n = struct.unpack_from("<HHI", b, f_o + 8 * i)
        key = (c, n, t)
        if prev is not None and not prev < key:
            err("field order")
        prev = key
    prev = None
    for i in range(m_n):
        c, p, n = struct.unpack_from("<HHI", b, m_o + 8 * i)
        key = (c, n, p)
        if c >= t_n or p >= p_n or n >= s_n:
            err("method idx")
        if prev is not None and not prev < key:
            err("method order")
        prev = key
    (mc,) = struct.unpack_from("<I", b, map_off)
    items = [struct.unpack_from("<HHII", b, map_off + 4 + 12 * i) for i in range(mc)]
    last = -1
    seen = set()
    for t, _, n, o in items:
        if o < last:
            err("map order")
        if t in seen:
            err("map dup")
        seen.add(t)
        last = o
        if t in (0x1000, 0x1001, 0x2001) and o % 4:
            err("map align %x" % t)
    counts = {0x0001: s_n, 0x0002: t_n, 0x0003: p_n, 0x0004: f_n, 0x0005: m_n, 0x0006: c_n}
    offs = {0x0001: s_o, 0x0002: t_o, 0x0003: p_o, 0x0004: f_o, 0x0005: m_o, 0x0006: c_o}
    for t, _, n, o in items:
        if t in counts and (counts[t] != n or offs[t] != o):
            err("map mismatch %x" % t)
    if items[-1][0] != 0x1000 or items[-1][3] != map_off:
        err("map last")
    if len(b) != map_off + 4 + 12 * mc:
        err("trailing")
    for i in range(c_n):
        cl, af, sup, itf, src, ann, cdo, sv = struct.unpack_from("<8I", b, c_o + 32 * i)
        sf, inf, dm, vm = [], [], [], []
        p = cdo
        a, p = uleb(b, p)
        bcount, p = uleb(b, p)
        c_, p = uleb(b, p)
        d_, p = uleb(b, p)
        idx = 0
        for _ in range(bcount):
            dlt, p = uleb(b, p)
            idx += dlt
            _, p = uleb(b, p)
            if idx >= f_n:
                err("class field idx")
        for cnt in (c_, d_):
            idx = 0
            for _ in range(cnt):
                dlt, p = uleb(b, p)
                idx += dlt
                fl, p = uleb(b, p)
                co, p = uleb(b, p)
                if idx >= m_n:
                    err("class method idx")
                if co:
                    if co % 4:
                        err("code align")
                    regs, ins, outs, tries, dbg, isz = struct.unpack_from("<HHHHII", b, co)
                    if ins > regs or tries or dbg:
                        err("code hdr")
                    if co + 16 + 2 * isz > map_off:
                        err("code size")
    return errs


if __name__ == "__main__":
    e = check(open(sys.argv[1], "rb").read())
    print("OK" if not e else "\n".join(e))
    sys.exit(1 if e else 0)
