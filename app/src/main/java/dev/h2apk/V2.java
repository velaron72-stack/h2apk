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

    private static byte[] digest(byte[][] sections, Journal j) throws GeneralSecurityException {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        List<byte[]> parts = new ArrayList<>();
        String[] names = {"записи ZIP", "центральный каталог", "EOCD"};
        int si = 0;
        for (byte[] s : sections) {
            int before = parts.size();
            for (int p = 0; p < s.length; p += CHUNK) {
                int len = Math.min(CHUNK, s.length - p);
                sha.update((byte) 0xa5);
                sha.update(le32(len));
                sha.update(s, p, len);
                parts.add(sha.digest());
            }
            j.f("подпись", "секция %d «%s»: %d байт -> %d чанк(ов) по 1 МиБ, SHA-256 каждого с префиксом 0xa5",
                    si + 1, names[si], s.length, parts.size() - before);
            si++;
        }
        sha.update((byte) 0x5a);
        sha.update(le32(parts.size()));
        for (byte[] d : parts) {
            sha.update(d);
        }
        return sha.digest();
    }

    static byte[] sign(Zip zip, Signer sg) throws GeneralSecurityException {
        return sign(zip, sg, Journal.NONE);
    }

    static byte[] sign(Zip zip, Signer sg, Journal j) throws GeneralSecurityException {
        byte[] body = zip.body();
        byte[] cd = zip.cd();
        j.f("zip", "центральный каталог: %d записей, %d байт, смещение %d", zip.count(), cd.length, body.length);
        byte[] eocd = Zip.eocd(zip.count(), cd.length, body.length);
        j.f("zip", "EOCD: %d байт", eocd.length);
        j.f("подпись", "схема APK Signature Scheme v2, алгоритм 0x0201 (ECDSA P-256 + SHA-256)");
        byte[] top = digest(new byte[][] {body, cd, eocd}, j);
        j.f("подпись", "корневой дайджест (0x5a + число чанков + дайджесты): %s", Journal.hex(top));

        byte[] digests = lp(lp(le32(ALGO), lp(top)));
        byte[] certs = lp(lp(sg.cert));
        byte[] attrs = le32(0);
        Bin sd = new Bin().bytes(digests).bytes(certs).bytes(attrs);
        byte[] signedData = sd.toBytes();

        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(sg.key);
        s.update(signedData);
        byte[] sig = s.sign();

        j.f("подпись", "signed data: %d байт (дайджесты %d, сертификат %d, доп. атрибуты 4)",
                signedData.length, digests.length, certs.length);
        j.f("подпись", "подпись ECDSA над signed data: %d байт (DER)", sig.length);
        j.f("подпись", "сертификат: %s, SHA-256 %s", sg.name(), sg.fingerprint());
        j.f("подпись", "публичный ключ SPKI: %d байт", sg.spki.length);
        byte[] signatures = lp(lp(le32(ALGO), lp(sig)));
        byte[] signer = lp(lp(signedData), signatures, lp(sg.spki));
        byte[] value = lp(signer);

        Bin pair = new Bin().u64(4L + value.length).u32(ID).bytes(value);
        long blockSize = pair.size() + 24L;
        Bin block = new Bin().u64(blockSize).bytes(pair.toBytes()).u64(blockSize);
        block.bytes("APK Sig Block 42".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        byte[] blk = block.toBytes();
        j.f("подпись", "блок подписи: пара id=0x%08x, размер блока %d байт, магия \"APK Sig Block 42\"", ID, blk.length);
        j.f("подпись", "блок вставлен между записями ZIP и центральным каталогом на смещении %d", body.length);
        j.f("подпись", "смещение центрального каталога в EOCD: %d -> %d", body.length, body.length + blk.length);

        Bin out = new Bin();
        out.bytes(body).bytes(blk).bytes(cd);
        out.bytes(Zip.eocd(zip.count(), cd.length, body.length + blk.length));
        return out.toBytes();
    }
}
