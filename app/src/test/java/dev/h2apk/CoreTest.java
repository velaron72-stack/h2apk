package dev.h2apk;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.Adler32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.junit.Test;

public class CoreTest {
    private static Signer signer;

    private static synchronized Signer signer() throws Exception {
        if (signer == null) {
            signer = Signer.create("H2APK");
        }
        return signer;
    }

    private static byte[] dex() throws IOException {
        return Files.readAllBytes(new File("src/main/assets/t").toPath());
    }

    private static byte[] icon() {
        byte[] b = new byte[300];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) (i * 31);
        }
        return b;
    }

    private static byte[] apk(String html) throws Exception {
        return ApkBuilder.build("Тест", "com.example.app", "1.2.3", html, icon(), dex(), signer());
    }

    private static long le(byte[] b, int o, int n) {
        long v = 0;
        for (int i = n - 1; i >= 0; i--) {
            v = (v << 8) | (b[o + i] & 0xff);
        }
        return v;
    }

    private static byte[] slice(byte[] b, long o, long l) {
        byte[] r = new byte[(int) l];
        System.arraycopy(b, (int) o, r, 0, (int) l);
        return r;
    }

    private static byte[] sha(byte[]... parts) throws Exception {
        MessageDigest m = MessageDigest.getInstance("SHA-256");
        for (byte[] p : parts) {
            m.update(p);
        }
        return m.digest();
    }

    private static byte[] chunked(byte[][] sections) throws Exception {
        List<byte[]> ds = new ArrayList<>();
        for (byte[] s : sections) {
            for (int p = 0; p < s.length; p += 1 << 20) {
                int l = Math.min(1 << 20, s.length - p);
                ds.add(sha(new byte[] {(byte) 0xa5}, slice(new byte[] {(byte) l, (byte) (l >> 8), (byte) (l >> 16), (byte) (l >> 24)}, 0, 4), slice(s, p, l)));
            }
        }
        int n = ds.size();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(0x5a);
        o.write(n);
        o.write(n >> 8);
        o.write(n >> 16);
        o.write(n >> 24);
        for (byte[] d : ds) {
            o.write(d);
        }
        return sha(o.toByteArray());
    }

    private static void verifyV2(byte[] apk) throws Exception {
        int eocd = apk.length - 22;
        assertEquals(0x06054b50L, le(apk, eocd, 4));
        long cdSize = le(apk, eocd + 12, 4);
        long cdOff = le(apk, eocd + 16, 4);
        assertEquals(eocd, cdOff + cdSize);
        assertEquals("APK Sig Block 42", new String(slice(apk, cdOff - 16, 16), StandardCharsets.US_ASCII));
        long size = le(apk, (int) cdOff - 24, 8);
        long start = cdOff - size - 8;
        assertEquals(size, le(apk, (int) start, 8));
        long p = start + 8;
        long end = cdOff - 24;
        byte[] value = null;
        while (p < end) {
            long len = le(apk, (int) p, 8);
            long id = le(apk, (int) p + 8, 4);
            if (id == 0x7109871aL) {
                value = slice(apk, p + 12, len - 4);
            }
            p += 8 + len;
        }
        assertEquals(end, p);
        assertNotNull(value);
        assertEquals(value.length - 4, le(value, 0, 4));
        int o = 4;
        long signerLen = le(value, o, 4);
        assertEquals(value.length, o + 4 + signerLen);
        o += 4;
        long sdLen = le(value, o, 4);
        byte[] signedData = slice(value, o + 4, sdLen);
        o += 4 + (int) sdLen;
        long sigsLen = le(value, o, 4);
        int so = o + 4;
        long recLen = le(value, so, 4);
        long algo = le(value, so + 4, 4);
        assertEquals(0x0201L, algo);
        long sigLen = le(value, so + 8, 4);
        byte[] sig = slice(value, so + 12, sigLen);
        assertEquals(sigsLen, 4 + recLen);
        o += 4 + (int) sigsLen;
        long pkLen = le(value, o, 4);
        byte[] spki = slice(value, o + 4, pkLen);
        assertEquals(value.length, o + 4 + pkLen);
        PublicKey pk = java.security.KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(spki));
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initVerify(pk);
        s.update(signedData);
        assertTrue(s.verify(sig));
        long digestsLen = le(signedData, 0, 4);
        long drec = le(signedData, 4, 4);
        assertEquals(digestsLen, 4 + drec);
        assertEquals(0x0201L, le(signedData, 8, 4));
        assertEquals(32, le(signedData, 12, 4));
        byte[] digest = slice(signedData, 16, 32);
        byte[] eocdCopy = slice(apk, eocd, 22);
        eocdCopy[16] = (byte) start;
        eocdCopy[17] = (byte) (start >> 8);
        eocdCopy[18] = (byte) (start >> 16);
        eocdCopy[19] = (byte) (start >> 24);
        byte[] expect = chunked(new byte[][] {slice(apk, 0, start), slice(apk, cdOff, cdSize), eocdCopy});
        assertArrayEquals(expect, digest);
        int certsAt = 4 + (int) digestsLen;
        long certsLen = le(signedData, certsAt, 4);
        long certLen = le(signedData, certsAt + 4, 4);
        assertEquals(certsLen, 4 + certLen);
        byte[] certBytes = slice(signedData, certsAt + 8, certLen);
        X509Certificate c = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(certBytes));
        c.verify(c.getPublicKey());
        assertArrayEquals(spki, c.getPublicKey().getEncoded());
    }

    @Test
    public void versionCodes() throws Exception {
        assertEquals(1000000L, ApkBuilder.versionCode("1"));
        assertEquals(1000000L, ApkBuilder.versionCode("1.0"));
        assertEquals(1002003L, ApkBuilder.versionCode("1.2.3"));
        assertEquals(1L, ApkBuilder.versionCode("0.0.0"));
        assertEquals(999999999L, ApkBuilder.versionCode("999.999.999"));
        for (String bad : new String[] {"", "a", "1.", ".1", "1.2.3.4", "1.0-beta", "1000", "1 2"}) {
            try {
                ApkBuilder.versionCode(bad);
                fail(bad);
            } catch (BuildException e) {
                assertFalse(e.getMessage().isEmpty());
            }
        }
    }

    @Test
    public void packageNames() throws Exception {
        for (String ok : new String[] {"com.example.app", "a.b", "my.App_1.x2"}) {
            ApkBuilder.checkPackage(ok);
        }
        for (String bad : new String[] {"", "app", "1a.b", "a..b", "a.b.", ".a.b", "a.1b", "a-b.c", "com.exa mple", "а.б"}) {
            try {
                ApkBuilder.checkPackage(bad);
                fail(bad);
            } catch (BuildException e) {
                assertFalse(e.getMessage().isEmpty());
            }
        }
    }

    @Test
    public void viewportInjection() {
        String has = "<html><head><meta name=\"viewport\" content=\"x\"></head></html>";
        assertEquals(has, Html.prepare(has));
        assertTrue(Html.prepare("<html><head><title>t</title></head><body></body></html>")
                .startsWith("<html><head><meta name=\"viewport\""));
        assertTrue(Html.prepare("<!DOCTYPE html><html lang=\"ru\"><body>x</body></html>")
                .contains("<html lang=\"ru\"><meta name=\"viewport\""));
        assertTrue(Html.prepare("<!DOCTYPE html>\n<p>x</p>").startsWith("<!DOCTYPE html><meta name=\"viewport\""));
        assertTrue(Html.prepare("<p>x</p>").startsWith("<meta name=\"viewport\""));
        assertTrue(Html.prepare("<HEAD ><TITLE>x</TITLE>").startsWith("<HEAD ><meta"));
        assertTrue(Html.prepare("<header>x</header>").startsWith("<meta"));
    }

    @Test
    public void signerRoundTrip() throws Exception {
        Signer a = signer();
        Signer b = Signer.load(a.export());
        assertArrayEquals(a.cert, b.cert);
        assertArrayEquals(a.spki, b.spki);
        assertArrayEquals(a.key.getEncoded(), b.key.getEncoded());
        X509Certificate c = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(a.cert));
        c.verify(c.getPublicKey());
        assertEquals("CN=H2APK", c.getSubjectX500Principal().getName());
        assertEquals(3, c.getVersion());
        assertEquals("SHA256withECDSA", c.getSigAlgName());
        try {
            Signer.load(new byte[3]);
            fail();
        } catch (java.security.GeneralSecurityException e) {
            assertNotNull(e.getMessage());
        }
    }

    @Test
    public void templateDexIsConsistent() throws Exception {
        byte[] d = dex();
        assertEquals("dex\n035\0", new String(slice(d, 0, 8), StandardCharsets.ISO_8859_1));
        assertEquals(d.length, le(d, 32, 4));
        Adler32 ad = new Adler32();
        ad.update(d, 12, d.length - 12);
        assertEquals(ad.getValue(), le(d, 8, 4));
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        sha1.update(d, 32, d.length - 32);
        assertArrayEquals(sha1.digest(), slice(d, 12, 20));
        assertTrue(d.length < 4096);
    }

    @Test
    public void apkStructure() throws Exception {
        String html = "<html><head></head><body><h1>Привет</h1></body></html>";
        byte[] apk = apk(html);
        File f = File.createTempFile("h2apk", ".apk");
        try {
            Files.write(f.toPath(), apk);
            try (ZipFile z = new ZipFile(f)) {
                List<String> names = new ArrayList<>();
                Enumeration<? extends ZipEntry> en = z.entries();
                while (en.hasMoreElements()) {
                    names.add(en.nextElement().getName());
                }
                assertEquals(java.util.Arrays.asList("AndroidManifest.xml", "classes.dex", "resources.arsc",
                        "res/i", "assets/index.html"), names);
                assertArrayEquals(dex(), read(z, "classes.dex"));
                assertArrayEquals(icon(), read(z, "res/i"));
                assertEquals(Html.prepare(html), new String(read(z, "assets/index.html"), StandardCharsets.UTF_8));
                assertEquals(ZipEntry.STORED, z.getEntry("resources.arsc").getMethod());
                assertArrayEquals(Arsc.build("res/i"), read(z, "resources.arsc"));
                assertArrayEquals(ApkBuilder.manifest("Тест", "com.example.app", "1.2.3"), read(z, "AndroidManifest.xml"));
            }
            assertEquals(0, arscDataOffset(apk) % 4);
            verifyV2(apk);
        } finally {
            f.delete();
        }
    }

    private static long arscDataOffset(byte[] apk) {
        int eocd = apk.length - 22;
        long count = le(apk, eocd + 10, 2);
        int q = (int) le(apk, eocd + 16, 4);
        for (int i = 0; i < count; i++) {
            long nl = le(apk, q + 28, 2);
            long el = le(apk, q + 30, 2);
            long cl = le(apk, q + 32, 2);
            String n = new String(slice(apk, q + 46, nl), StandardCharsets.US_ASCII);
            if (n.equals("resources.arsc")) {
                long lo = le(apk, q + 42, 4);
                long lnl = le(apk, (int) lo + 26, 2);
                long lel = le(apk, (int) lo + 28, 2);
                return lo + 30 + lnl + lel;
            }
            q += 46 + (int) (nl + el + cl);
        }
        return -1;
    }

    private static byte[] read(ZipFile z, String name) throws IOException {
        try (InputStream in = z.getInputStream(z.getEntry(name))) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                o.write(buf, 0, n);
            }
            return o.toByteArray();
        }
    }

    @Test
    public void largeHtmlSpansChunks() throws Exception {
        StringBuilder sb = new StringBuilder("<html><body>");
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 2000000; i++) {
            sb.append((char) (33 + r.nextInt(93)));
        }
        sb.append("</body></html>");
        byte[] apk = apk(sb.toString());
        assertTrue(apk.length > (1 << 20));
        verifyV2(apk);
    }

    @Test
    public void validationMessages() throws Exception {
        String[][] bad = {
            {"", "com.a.b", "1.0", "<p>x</p>"},
            {"  ", "com.a.b", "1.0", "<p>x</p>"},
            {"A", "bad", "1.0", "<p>x</p>"},
            {"A", "com.a.b", "x", "<p>x</p>"},
            {"A", "com.a.b", "1.0", "   "},
        };
        for (String[] c : bad) {
            try {
                ApkBuilder.build(c[0], c[1], c[2], c[3], icon(), dex(), signer());
                fail(c[0] + c[1] + c[2] + c[3]);
            } catch (BuildException e) {
                assertFalse(e.getMessage().isEmpty());
            }
        }
        try {
            ApkBuilder.build("A", "com.a.b", "1.0", "<p>x</p>", new byte[0], dex(), signer());
            fail();
        } catch (BuildException e) {
            assertFalse(e.getMessage().isEmpty());
        }
        try {
            ApkBuilder.build("A", "com.a.b", "1.0", "<p>x</p>", icon(), new byte[10], signer());
            fail();
        } catch (BuildException e) {
            assertFalse(e.getMessage().isEmpty());
        }
    }

    @Test
    public void manifestHeaderIsConsistent() throws Exception {
        byte[] m = ApkBuilder.manifest("Имя", "com.example.app", "1.0");
        assertEquals(0x0003L, le(m, 0, 2));
        assertEquals(m.length, le(m, 4, 4));
        byte[] r = Arsc.build("res/i");
        assertEquals(0x0002L, le(r, 0, 2));
        assertEquals(r.length, le(r, 4, 4));
    }
}
