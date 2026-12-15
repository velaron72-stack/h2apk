package dev.h2apk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class JournalTest {
    private static byte[] dex() throws Exception {
        return Files.readAllBytes(new File("src/main/assets/t").toPath());
    }

    private static byte[] icon() {
        byte[] b = new byte[40];
        b[0] = 'R';
        b[1] = 'I';
        b[2] = 'F';
        b[3] = 'F';
        b[8] = 'W';
        b[9] = 'E';
        b[10] = 'B';
        b[11] = 'P';
        return b;
    }

    @Test
    public void buildProducesDetailedLog() throws Exception {
        final List<String> seen = new ArrayList<>();
        Journal j = new Journal(new Journal.Sink() {
            @Override
            public void line(String s) {
                seen.add(s);
            }
        });
        byte[] apk = ApkBuilder.build("Имя", "com.example.app", "1.2.3", "<p>x</p>", icon(), dex(),
                Signer.create("H2APK"), j);
        String text = j.text();
        assertEquals(seen.size(), text.split("\n").length);
        assertTrue(seen.size() > 60);
        for (String tag : new String[] {"вход", "проверка", "версия", "иконка", "dex", "html", "axml", "arsc", "zip", "подпись", "итог"}) {
            assertTrue(tag, text.contains(" " + tag + " "));
        }
        for (String part : new String[] {"versionCode 1002003", "RIFF/WebP", "Adler-32", "совпала", "meta viewport добавлен",
            "карта ресурсов", "0x01010003", "android:versionCode", "resources.arsc", "0x7f010000", "assets/index.html",
            "корневой дайджест", "APK Signature Scheme v2", "блок подписи", "SHA-256", "сборка завершена"}) {
            assertTrue(part, text.contains(part));
        }
        assertTrue(text.contains("APK: " + apk.length + " байт"));
        for (String line : seen) {
            assertTrue(line, line.startsWith("["));
        }
    }

    @Test
    public void htmlAnalysisAndTimings() throws Exception {
        Journal j = new Journal(null);
        String html = "<!DOCTYPE html><html><head><title>Тест</title><script>1</script></head><body>"
                + "<img src=\"https://example.com/a.png\"><canvas></canvas>\nпривет</body></html>";
        ApkBuilder.build("A", "com.a.b", "1", html, icon(), dex(), Signer.create("H2APK"), j);
        String text = j.text();
        for (String part : new String[] {"строк 2", "не-ASCII символов 10", "doctype: есть", "<title>: \"Тест\"", "script 1",
            "canvas 1", "внешних http(s)-адресов: 1", "example.com", "время по этапам", "манифест", "+"}) {
            assertTrue(part, text.contains(part));
        }
        Journal k = new Journal(null);
        ApkBuilder.build("A", "com.a.b", "1", "<p>x</p>", icon(), dex(), Signer.create("H2APK"), k);
        assertTrue(k.text().contains("предупреждение: нет <!DOCTYPE html>"));
        assertTrue(k.text().contains("внешних http(s)-адресов нет"));
    }

    @Test
    public void traceListsCauses() {
        Throwable t = new RuntimeException("верх", new IllegalStateException("корень"));
        String s = Journal.trace(t, 2);
        assertTrue(s.contains("java.lang.RuntimeException: верх"));
        assertTrue(s.contains("причина: java.lang.IllegalStateException: корень"));
        assertTrue(s.contains("    at "));
    }

    @Test
    public void noneJournalStaysEmpty() throws Exception {
        Journal.NONE.d("x", "y");
        Journal.NONE.f("x", "%d", 1);
        assertEquals("", Journal.NONE.text());
        byte[] a = ApkBuilder.build("A", "com.a.b", "1", "<p>x</p>", icon(), dex(), Signer.create("H2APK"));
        assertTrue(a.length > 0);
        assertEquals("", Journal.NONE.text());
    }

    @Test
    public void corruptDexIsRejectedWithReason() throws Exception {
        byte[] d = dex();
        d[d.length - 1] ^= 0x55;
        Journal j = new Journal(null);
        try {
            ApkBuilder.build("A", "com.a.b", "1", "<p>x</p>", icon(), d, Signer.create("H2APK"), j);
            fail();
        } catch (BuildException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("контрольная сумма"));
        }
        assertTrue(j.text().contains("НЕ СОВПАЛА"));
        byte[] bad = dex();
        bad[0] = 'x';
        try {
            ApkBuilder.build("A", "com.a.b", "1", "<p>x</p>", icon(), bad, Signer.create("H2APK"), new Journal(null));
            fail();
        } catch (BuildException e) {
            assertTrue(e.getMessage().contains("сигнатура"));
        }
    }

    @Test
    public void helpers() {
        assertEquals("0aff", Journal.hex(new byte[] {10, (byte) 255}));
        assertEquals("0a…", Journal.hex(new byte[] {10, (byte) 255}, 1));
        assertEquals("a\\nb", Journal.clip("a\nb", 10));
        assertEquals("abc…", Journal.clip("abcdef", 3));
        assertFalse(Journal.clip("", 3).contains("…"));
    }

    @Test
    public void viewportNoteWhenPresent() throws Exception {
        Journal j = new Journal(null);
        ApkBuilder.build("A", "com.a.b", "1", "<meta name=\"viewport\" content=\"x\"><p>x</p>", icon(), dex(),
                Signer.create("H2APK"), j);
        assertTrue(j.text().contains("meta viewport уже есть"));
    }
}
