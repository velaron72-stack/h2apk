import hashlib
import struct
import sys
import zlib

ACTIVITY = "Landroid/app/Activity;"
WEBVIEW = "Landroid/webkit/WebView;"
WSET = "Landroid/webkit/WebSettings;"
WCC = "Landroid/webkit/WebChromeClient;"
WVC = "Landroid/webkit/WebViewClient;"
CTX = "Landroid/content/Context;"
BUNDLE = "Landroid/os/Bundle;"
VIEW = "Landroid/view/View;"
STRING = "Ljava/lang/String;"
SELF = "La/a;"
URL = "file:///android_asset/index.html"

PROTOS = {
    "V": ("V", []),
    "Z": ("Z", []),
    "VBundle": ("V", [BUNDLE]),
    "ZI": ("Z", ["I"]),
    "VCtx": ("V", [CTX]),
    "VView": ("V", [VIEW]),
    "VZ": ("V", ["Z"]),
    "VWcc": ("V", [WCC]),
    "VWvc": ("V", [WVC]),
    "VStr": ("V", [STRING]),
    "Set": (WSET, []),
}

METHODS = [
    (SELF, "<init>", "V"),
    (SELF, "onBackPressed", "V"),
    (SELF, "onCreate", "VBundle"),
    (ACTIVITY, "<init>", "V"),
    (ACTIVITY, "onBackPressed", "V"),
    (ACTIVITY, "onCreate", "VBundle"),
    (ACTIVITY, "requestWindowFeature", "ZI"),
    (ACTIVITY, "setContentView", "VView"),
    (WCC, "<init>", "V"),
    (WVC, "<init>", "V"),
    (WSET, "setDomStorageEnabled", "VZ"),
    (WSET, "setJavaScriptEnabled", "VZ"),
    (WEBVIEW, "<init>", "VCtx"),
    (WEBVIEW, "canGoBack", "Z"),
    (WEBVIEW, "getSettings", "Set"),
    (WEBVIEW, "goBack", "V"),
    (WEBVIEW, "loadUrl", "VStr"),
    (WEBVIEW, "setWebChromeClient", "VWcc"),
    (WEBVIEW, "setWebViewClient", "VWvc"),
]

FIELDS = [(SELF, WEBVIEW, "w")]


def shorty_of(ret, params):
    def c(t):
        return t if len(t) == 1 else "L"
    return c(ret) + "".join(c(p) for p in params)


def uleb(v):
    out = bytearray()
    while True:
        b = v & 0x7F
        v >>= 7
        if v:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def mutf8(s):
    return s.encode("utf-8") + b"\0"


def build():
    types = set()
    strings = set(["<init>", URL, "w"])
    for cls, name, proto in METHODS:
        types.add(cls)
        strings.add(name)
        ret, params = PROTOS[proto]
        types.add(ret)
        types.update(params)
        strings.add(shorty_of(ret, params))
    for cls, typ, name in FIELDS:
        types.update([cls, typ])
        strings.add(name)
    strings.update(types)
    strings = sorted(strings, key=lambda s: s.encode("utf-16-be"))
    sidx = {s: i for i, s in enumerate(strings)}
    tlist = sorted(types, key=lambda t: sidx[t])
    tidx = {t: i for i, t in enumerate(tlist)}

    proto_items = {}
    for key, (ret, params) in PROTOS.items():
        proto_items[key] = (tidx[ret], tuple(tidx[p] for p in params), shorty_of(ret, params))
    proto_order = sorted(proto_items, key=lambda k: (proto_items[k][0], proto_items[k][1]))
    pidx = {k: i for i, k in enumerate(proto_order)}

    field_list = sorted(FIELDS, key=lambda f: (tidx[f[0]], sidx[f[2]], tidx[f[1]]))
    fidx = {f: i for i, f in enumerate(field_list)}

    method_list = sorted(METHODS, key=lambda m: (tidx[m[0]], sidx[m[1]], pidx[m[2]]))
    midx = {m: i for i, m in enumerate(method_list)}

    def M(cls, name, proto):
        return midx[(cls, name, proto)]

    fw = fidx[FIELDS[0]]
    T = tidx

    def invoke(op, method, regs):
        n = len(regs)
        r = list(regs) + [0] * (5 - n)
        u0 = (n << 12) | (r[4] << 8) | op
        u2 = (r[3] << 12) | (r[2] << 8) | (r[1] << 4) | r[0]
        return [u0, method, u2]

    INV_VIRTUAL, INV_SUPER, INV_DIRECT = 0x6E, 0x6F, 0x70

    ctor = []
    ctor += invoke(INV_DIRECT, M(ACTIVITY, "<init>", "V"), [0])
    ctor += [0x000E]

    this_, bundle = 3, 4
    oc = []
    oc += invoke(INV_SUPER, M(ACTIVITY, "onCreate", "VBundle"), [this_, bundle])
    oc += [(1 << 12) | (0 << 8) | 0x12]
    oc += invoke(INV_VIRTUAL, M(ACTIVITY, "requestWindowFeature", "ZI"), [this_, 0])
    oc += [(1 << 8) | 0x22, T[WEBVIEW]]
    oc += invoke(INV_DIRECT, M(WEBVIEW, "<init>", "VCtx"), [1, this_])
    oc += [(this_ << 12) | (1 << 8) | 0x5B, fw]
    oc += invoke(INV_VIRTUAL, M(WEBVIEW, "getSettings", "Set"), [1])
    oc += [(2 << 8) | 0x0C]
    oc += invoke(INV_VIRTUAL, M(WSET, "setJavaScriptEnabled", "VZ"), [2, 0])
    oc += invoke(INV_VIRTUAL, M(WSET, "setDomStorageEnabled", "VZ"), [2, 0])
    oc += [(2 << 8) | 0x22, T[WCC]]
    oc += invoke(INV_DIRECT, M(WCC, "<init>", "V"), [2])
    oc += invoke(INV_VIRTUAL, M(WEBVIEW, "setWebChromeClient", "VWcc"), [1, 2])
    oc += [(2 << 8) | 0x22, T[WVC]]
    oc += invoke(INV_DIRECT, M(WVC, "<init>", "V"), [2])
    oc += invoke(INV_VIRTUAL, M(WEBVIEW, "setWebViewClient", "VWvc"), [1, 2])
    oc += [(2 << 8) | 0x1A, sidx[URL]]
    oc += invoke(INV_VIRTUAL, M(WEBVIEW, "loadUrl", "VStr"), [1, 2])
    oc += invoke(INV_VIRTUAL, M(ACTIVITY, "setContentView", "VView"), [this_, 1])
    oc += [0x000E]

    obp = []
    obp += [(2 << 12) | (0 << 8) | 0x54, fw]
    obp += invoke(INV_VIRTUAL, M(WEBVIEW, "canGoBack", "Z"), [0])
    obp += [(1 << 8) | 0x0A]
    branch_at = len(obp)
    obp += [(1 << 8) | 0x38, 0]
    obp += invoke(INV_VIRTUAL, M(WEBVIEW, "goBack", "V"), [0])
    obp += [0x000E]
    target = len(obp)
    obp[branch_at + 1] = target - branch_at
    obp += invoke(INV_SUPER, M(ACTIVITY, "onBackPressed", "V"), [2])
    obp += [0x000E]

    def code_item(regs, ins, outs, insns):
        b = struct.pack("<HHHHII", regs, ins, outs, 0, 0, len(insns))
        return b + struct.pack("<%dH" % len(insns), *insns)

    codes = {
        "ctor": code_item(1, 1, 1, ctor),
        "onCreate": code_item(5, 2, 2, oc),
        "onBackPressed": code_item(3, 1, 1, obp),
    }

    header_size = 0x70
    off = header_size
    string_ids_off = off
    off += 4 * len(strings)
    type_ids_off = off
    off += 4 * len(tlist)
    proto_ids_off = off
    off += 12 * len(proto_order)
    field_ids_off = off
    off += 8 * len(field_list)
    method_ids_off = off
    off += 8 * len(method_list)
    class_defs_off = off
    off += 32
    data_off = off

    data = bytearray()

    def at():
        return data_off + len(data)

    def align(n):
        while at() % n:
            data.append(0)

    tl_offsets = {}
    tl_start = None
    tl_count = 0
    for params in sorted(set(p[1] for p in proto_items.values() if p[1])):
        align(4)
        if tl_start is None:
            tl_start = at()
        tl_offsets[params] = at()
        data.extend(struct.pack("<I", len(params)))
        data.extend(struct.pack("<%dH" % len(params), *params))
        tl_count += 1
    align(4)

    code_start = at()
    code_off = {}
    for name in ("ctor", "onBackPressed", "onCreate"):
        align(4)
        code_off[name] = at()
        data.extend(codes[name])
    align(4)

    cd_start = at()
    cdata = bytearray()
    cdata += uleb(0) + uleb(1) + uleb(1) + uleb(2)
    cdata += uleb(fw) + uleb(0x2)
    cdata += uleb(midx[(SELF, "<init>", "V")]) + uleb(0x10001) + uleb(code_off["ctor"])
    obp_i = midx[(SELF, "onBackPressed", "V")]
    oc_i = midx[(SELF, "onCreate", "VBundle")]
    cdata += uleb(obp_i) + uleb(0x1) + uleb(code_off["onBackPressed"])
    cdata += uleb(oc_i - obp_i) + uleb(0x4) + uleb(code_off["onCreate"])
    data.extend(cdata)

    str_start = at()
    str_off = {}
    for s in strings:
        str_off[s] = at()
        data.extend(uleb(len(s.encode("utf-16-le")) // 2))
        data.extend(mutf8(s))

    align(4)
    map_off = at()
    map_items = [
        (0x0000, 1, 0),
        (0x0001, len(strings), string_ids_off),
        (0x0002, len(tlist), type_ids_off),
        (0x0003, len(proto_order), proto_ids_off),
        (0x0004, len(field_list), field_ids_off),
        (0x0005, len(method_list), method_ids_off),
        (0x0006, 1, class_defs_off),
        (0x1001, tl_count, tl_start),
        (0x2001, 3, code_start),
        (0x2000, 1, cd_start),
        (0x2002, len(strings), str_start),
        (0x1000, 1, map_off),
    ]
    data.extend(struct.pack("<I", len(map_items)))
    for t, n, o in map_items:
        data.extend(struct.pack("<HHII", t, 0, n, o))

    file_size = data_off + len(data)

    body = bytearray()
    for s in strings:
        body += struct.pack("<I", str_off[s])
    for t in tlist:
        body += struct.pack("<I", sidx[t])
    for k in proto_order:
        ret, params, shorty = proto_items[k]
        body += struct.pack("<III", sidx[shorty], ret, tl_offsets[params] if params else 0)
    for f in field_list:
        body += struct.pack("<HHI", tidx[f[0]], tidx[f[1]], sidx[f[2]])
    for m in method_list:
        body += struct.pack("<HHI", tidx[m[0]], pidx[m[2]], sidx[m[1]])
    body += struct.pack("<IIIIIIII", tidx[SELF], 0x1, tidx[ACTIVITY], 0, 0xFFFFFFFF, 0, cd_start, 0)

    hdr = bytearray()
    hdr += b"dex\n035\0"
    hdr += b"\0" * 4
    hdr += b"\0" * 20
    hdr += struct.pack("<I", file_size)
    hdr += struct.pack("<I", header_size)
    hdr += struct.pack("<I", 0x12345678)
    hdr += struct.pack("<II", 0, 0)
    hdr += struct.pack("<I", map_off)
    hdr += struct.pack("<II", len(strings), string_ids_off)
    hdr += struct.pack("<II", len(tlist), type_ids_off)
    hdr += struct.pack("<II", len(proto_order), proto_ids_off)
    hdr += struct.pack("<II", len(field_list), field_ids_off)
    hdr += struct.pack("<II", len(method_list), method_ids_off)
    hdr += struct.pack("<II", 1, class_defs_off)
    hdr += struct.pack("<II", file_size - data_off, data_off)
    assert len(hdr) == header_size

    out = bytearray(hdr) + body + data
    assert len(out) == file_size
    sig = hashlib.sha1(bytes(out[32:])).digest()
    out[12:32] = sig
    chk = zlib.adler32(bytes(out[12:])) & 0xFFFFFFFF
    out[8:12] = struct.pack("<I", chk)
    return bytes(out)


if __name__ == "__main__":
    data = build()
    with open(sys.argv[1], "wb") as f:
        f.write(data)
    print(len(data))
