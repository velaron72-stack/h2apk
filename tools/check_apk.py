import hashlib
import struct
import sys
import zipfile

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec


def u32(b, o):
    return struct.unpack_from("<I", b, o)[0]


def u64(b, o):
    return struct.unpack_from("<Q", b, o)[0]


def lp(b, o):
    n = u32(b, o)
    return b[o + 4:o + 4 + n], o + 4 + n


def chunk_digest(sections):
    ds = []
    for s in sections:
        for p in range(0, len(s), 1 << 20):
            c = s[p:p + (1 << 20)]
            ds.append(hashlib.sha256(b"\xa5" + struct.pack("<I", len(c)) + c).digest())
    return hashlib.sha256(b"\x5a" + struct.pack("<I", len(ds)) + b"".join(ds)).digest()


def verify_v2(apk):
    eocd = len(apk) - 22
    assert u32(apk, eocd) == 0x06054B50, "eocd"
    cd_size, cd_off = u32(apk, eocd + 12), u32(apk, eocd + 16)
    assert cd_off + cd_size == eocd
    assert apk[cd_off - 16:cd_off] == b"APK Sig Block 42"
    size = u64(apk, cd_off - 24)
    start = cd_off - size - 8
    assert u64(apk, start) == size
    p = start + 8
    pairs = {}
    while p < cd_off - 24:
        n = u64(apk, p)
        pairs[u32(apk, p + 8)] = apk[p + 12:p + 8 + n]
        p += 8 + n
    assert p == cd_off - 24
    value = pairs[0x7109871A]
    signers, _ = lp(value, 0)
    signer, _ = lp(signers, 0)
    signed, o = lp(signer, 0)
    sigs, o = lp(signer, o)
    pk, o = lp(signer, o)
    assert o == len(signer)
    rec, _ = lp(sigs, 0)
    algo = u32(rec, 0)
    sig, _ = lp(rec, 4)
    assert algo == 0x0201
    key = serialization.load_der_public_key(pk)
    key.verify(sig, signed, ec.ECDSA(hashes.SHA256()))
    digs, o = lp(signed, 0)
    certs, o = lp(signed, o)
    attrs, o = lp(signed, o)
    assert o == len(signed) and attrs == b""
    drec, _ = lp(digs, 0)
    assert u32(drec, 0) == 0x0201
    dig, _ = lp(drec, 4)
    eocd_b = bytearray(apk[eocd:])
    eocd_b[16:20] = struct.pack("<I", start)
    assert dig == chunk_digest([apk[:start], apk[cd_off:cd_off + cd_size], bytes(eocd_b)]), "digest"
    cert_der, _ = lp(certs, 0)
    cert = x509.load_der_x509_certificate(cert_der)
    assert cert.public_key().public_bytes(
        serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo) == pk
    cert.public_key().verify(cert.signature, cert.tbs_certificate_bytes, ec.ECDSA(cert.signature_hash_algorithm))
    return cert


def check(path):
    apk = open(path, "rb").read()
    cert = verify_v2(apk)
    z = zipfile.ZipFile(path)
    assert z.testzip() is None
    info = z.getinfo("resources.arsc")
    assert info.compress_type == 0
    with open(path, "rb") as f:
        f.seek(info.header_offset)
        h = f.read(30)
    name_len, extra_len = struct.unpack_from("<HH", h, 26)
    assert (info.header_offset + 30 + name_len + extra_len) % 4 == 0, "arsc alignment"
    return cert, z


if __name__ == "__main__":
    cert, z = check(sys.argv[1])
    print("v2 ok; cert", cert.subject.rfc4514_string(), cert.not_valid_before_utc, cert.not_valid_after_utc)
    print([i.filename for i in z.infolist()])
