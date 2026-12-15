package dev.h2apk;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.ArrayList;
import java.util.List;

final class V2 {
    private static final int CHUNK = 1 << 20;
    private static final int ALGO = 0x0201;
    private static final int ID = 0x7109871a;

    private V2() {
    }

    private static byte[] le32(long v) {
        return new Bin().u32(v).toBytes();
    }

    private static byte[] lp(byte[]... parts) {
        Bin in = new Bin();
        for (byte[] p : parts) {
            in.bytes(p);
        }
        return new Bin().u32(in.size()).bytes(in.toBytes()).toBytes();
    }

    private static byte[] digest(byte[][] sections) throws GeneralSecurityException {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        List<byte[]> parts = new ArrayList<>();
        for (byte[] s : sections) {
            for (int p = 0; p < s.length; p += CHUNK) {
                int len = Math.min(CHUNK, s.length - p);
                sha.update((byte) 0xa5);
                sha.update(le32(len));
                sha.update(s, p, len);
                parts.add(sha.digest());
            }
        }
        sha.update((byte) 0x5a);
        sha.update(le32(parts.size()));
        for (byte[] d : parts) {
            sha.update(d);
        }
        return sha.digest();
    }

    static byte[] sign(Zip zip, Signer sg) throws GeneralSecurityException {
        byte[] body = zip.body();
        byte[] cd = zip.cd();
        byte[] eocd = Zip.eocd(zip.count(), cd.length, body.length);
        byte[] top = digest(new byte[][] {body, cd, eocd});

        byte[] digests = lp(lp(le32(ALGO), lp(top)));
        byte[] certs = lp(lp(sg.cert));
        byte[] attrs = le32(0);
        Bin sd = new Bin().bytes(digests).bytes(certs).bytes(attrs);
        byte[] signedData = sd.toBytes();

        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(sg.key);
        s.update(signedData);
        byte[] sig = s.sign();

        byte[] signatures = lp(lp(le32(ALGO), lp(sig)));
        byte[] signer = lp(lp(signedData), signatures, lp(sg.spki));
        byte[] value = lp(signer);

        Bin pair = new Bin().u64(4L + value.length).u32(ID).bytes(value);
        long blockSize = pair.size() + 24L;
        Bin block = new Bin().u64(blockSize).bytes(pair.toBytes()).u64(blockSize);
        block.bytes("APK Sig Block 42".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        byte[] blk = block.toBytes();

        Bin out = new Bin();
        out.bytes(body).bytes(blk).bytes(cd);
        out.bytes(Zip.eocd(zip.count(), cd.length, body.length + blk.length));
        return out.toBytes();
    }
}
