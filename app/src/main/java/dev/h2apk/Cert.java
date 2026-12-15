package dev.h2apk;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;

final class Cert {
    private static final byte[] ALG = {
        0x30, 0x0a, 0x06, 0x08, 0x2a, (byte) 0x86, 0x48, (byte) 0xce, 0x3d, 0x04, 0x03, 0x02
    };

    private Cert() {
    }

    static byte[] tlv(int tag, byte[]... parts) {
        int len = 0;
        for (byte[] p : parts) {
            len += p.length;
        }
        Bin o = new Bin();
        o.u8(tag);
        if (len < 128) {
            o.u8(len);
        } else if (len < 256) {
            o.u8(0x81).u8(len);
        } else {
            o.u8(0x82).u8(len >>> 8).u8(len);
        }
        for (byte[] p : parts) {
            o.bytes(p);
        }
        return o.toBytes();
    }

    private static byte[] name(String cn) {
        byte[] oid = {0x06, 0x03, 0x55, 0x04, 0x03};
        byte[] val = tlv(0x0c, cn.getBytes(StandardCharsets.UTF_8));
        return tlv(0x30, tlv(0x31, tlv(0x30, oid, val)));
    }

    private static byte[] ascii(int tag, String s) {
        return tlv(tag, s.getBytes(StandardCharsets.US_ASCII));
    }

    static byte[] selfSigned(PrivateKey key, byte[] spki, String cn) throws GeneralSecurityException {
        byte[] serial = new byte[8];
        new SecureRandom().nextBytes(serial);
        serial[0] = (byte) ((serial[0] & 0x3f) | 0x40);
        byte[] version = {(byte) 0xa0, 0x03, 0x02, 0x01, 0x02};
        byte[] validity = tlv(0x30, ascii(0x17, "200101000000Z"), ascii(0x18, "20991231235959Z"));
        byte[] subject = name(cn);
        byte[] tbs = tlv(0x30, version, tlv(0x02, serial), ALG, subject, validity, subject, spki);
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(key);
        s.update(tbs);
        byte[] sig = s.sign();
        byte[] bits = new byte[sig.length + 1];
        System.arraycopy(sig, 0, bits, 1, sig.length);
        return tlv(0x30, tbs, ALG, tlv(0x03, bits));
    }
}
