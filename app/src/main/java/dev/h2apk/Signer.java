package dev.h2apk;

import java.io.ByteArrayInputStream;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;

final class Signer {
    final PrivateKey key;
    final byte[] cert;
    final byte[] spki;

    private Signer(PrivateKey key, byte[] cert, byte[] spki) {
        this.key = key;
        this.cert = cert;
        this.spki = spki;
    }

    static Signer create(String cn) throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = g.generateKeyPair();
        byte[] spki = kp.getPublic().getEncoded();
        byte[] cert = Cert.selfSigned(kp.getPrivate(), spki, cn);
        return new Signer(kp.getPrivate(), cert, spki);
    }

    String fingerprint() throws GeneralSecurityException {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(cert);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i++) {
            if (i > 0) {
                sb.append(':');
            }
            sb.append(Character.forDigit((d[i] >> 4) & 15, 16)).append(Character.forDigit(d[i] & 15, 16));
        }
        return sb.toString().toUpperCase(java.util.Locale.ROOT);
    }

    String name() throws GeneralSecurityException {
        X509Certificate c = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(cert));
        String n = c.getSubjectX500Principal().getName();
        return n.startsWith("CN=") ? n.substring(3) : n;
    }

    byte[] export() {
        byte[] pk = key.getEncoded();
        return new Bin().u32(pk.length).bytes(pk).bytes(cert).toBytes();
    }

    static Signer load(byte[] blob) throws GeneralSecurityException {
        if (blob.length < 8) {
            throw new GeneralSecurityException("short key blob");
        }
        int n = (blob[0] & 0xff) | (blob[1] & 0xff) << 8 | (blob[2] & 0xff) << 16 | (blob[3] & 0xff) << 24;
        if (n <= 0 || n > blob.length - 4) {
            throw new GeneralSecurityException("bad key blob");
        }
        byte[] pk = new byte[n];
        System.arraycopy(blob, 4, pk, 0, n);
        byte[] cert = new byte[blob.length - 4 - n];
        System.arraycopy(blob, 4 + n, cert, 0, cert.length);
        PrivateKey key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(pk));
        byte[] spki = CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(cert)).getPublicKey().getEncoded();
        return new Signer(key, cert, spki);
    }
}
