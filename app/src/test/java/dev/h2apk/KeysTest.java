package dev.h2apk;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.file.Files;

import org.junit.Test;

public class KeysTest {
    private static File dir() throws Exception {
        return Files.createTempDirectory("h2apkkeys").toFile();
    }

    @Test
    public void nameValidation() throws Exception {
        assertEquals("H2APK", Keys.checkName(""));
        assertEquals("H2APK", Keys.checkName("   "));
        assertEquals("Мой ключ-1.x_y", Keys.checkName("  Мой ключ-1.x_y "));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 64; i++) {
            sb.append('a');
        }
        assertEquals(64, Keys.checkName(sb.toString()).length());
        for (String bad : new String[] {sb + "a", "a,b", "a=b", "CN=x", "a\nb", "a/b", "\"q\"", "a+b", "<x>"}) {
            try {
                Keys.checkName(bad);
                fail(bad);
            } catch (BuildException e) {
                assertFalse(e.getMessage().isEmpty());
            }
        }
    }

    @Test
    public void createLoadAndReplace() throws Exception {
        File f = new File(dir(), "k");
        assertEquals(null, Keys.load(f));
        Signer a = Keys.create(f, "Мой ключ");
        assertEquals("Мой ключ", a.name());
        assertTrue(f.isFile());
        assertFalse(new File(f.getPath() + ".tmp").exists());
        Signer b = Keys.load(f);
        assertNotNull(b);
        assertArrayEquals(a.cert, b.cert);
        assertEquals("Мой ключ", b.name());
        assertEquals(a.fingerprint(), b.fingerprint());
        Signer c = Keys.create(f, "Other");
        assertEquals("Other", Keys.load(f).name());
        assertFalse(a.fingerprint().equals(c.fingerprint()));
    }

    @Test
    public void fingerprintFormat() throws Exception {
        String fp = Signer.create("H2APK").fingerprint();
        assertEquals(32 * 3 - 1, fp.length());
        assertTrue(fp.matches("([0-9A-F]{2}:){31}[0-9A-F]{2}"));
    }

    @Test
    public void invalidNameDoesNotTouchExistingKey() throws Exception {
        File f = new File(dir(), "k");
        Signer a = Keys.create(f, "First");
        try {
            Keys.create(f, "bad,name");
            fail();
        } catch (BuildException e) {
            assertEquals(a.fingerprint(), Keys.load(f).fingerprint());
        }
    }

    @Test
    public void loadOrCreateRecovers() throws Exception {
        File f = new File(dir(), "k");
        Signer a = Keys.loadOrCreate(f);
        assertEquals(Keys.DEFAULT_NAME, a.name());
        assertEquals(a.fingerprint(), Keys.loadOrCreate(f).fingerprint());
        Files.write(f.toPath(), new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9});
        Signer b = Keys.loadOrCreate(f);
        assertFalse(a.fingerprint().equals(b.fingerprint()));
        assertEquals(b.fingerprint(), Keys.load(f).fingerprint());
    }

    @Test
    public void customKeySignsApk() throws Exception {
        File f = new File(dir(), "k");
        Signer s = Keys.create(f, "Custom Owner");
        byte[] dex = Files.readAllBytes(new File("src/main/assets/t").toPath());
        byte[] apk = ApkBuilder.build("A", "com.a.b", "1.0", "<p>x</p>", new byte[] {1, 2, 3}, dex, Keys.load(f));
        assertTrue(apk.length > 0);
        assertEquals("Custom Owner", s.name());
    }
}
