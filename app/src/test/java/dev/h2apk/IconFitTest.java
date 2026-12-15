package dev.h2apk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class IconFitTest {
    private static IconFit.Encoder model(final List<String> calls) {
        return new IconFit.Encoder() {
            @Override
            public byte[] encode(int size, int quality) {
                calls.add(size + ":" + quality);
                return new byte[size * quality / 4];
            }
        };
    }

    @Test
    public void firstAttemptWinsWithoutLimit() throws Exception {
        List<String> calls = new ArrayList<>();
        IconFit.Result r = IconFit.fit(model(calls), Integer.MAX_VALUE, Journal.NONE);
        assertEquals(1, calls.size());
        assertEquals(144, r.size);
        assertEquals(80, r.quality);
    }

    @Test
    public void stepsDownUntilItFits() throws Exception {
        List<String> calls = new ArrayList<>();
        IconFit.Result r = IconFit.fit(model(calls), 2048, Journal.NONE);
        assertTrue(r.data.length <= 2048);
        assertTrue(calls.size() > 1);
        int idx = calls.size() - 1;
        assertEquals(r.size + ":" + r.quality, calls.get(idx));
        for (int i = 0; i < idx; i++) {
            String[] p = calls.get(i).split(":");
            assertTrue(Integer.parseInt(p[0]) * Integer.parseInt(p[1]) / 4 > 2048);
        }
    }

    @Test
    public void returnsSmallestWhenNothingFits() throws Exception {
        List<String> calls = new ArrayList<>();
        IconFit.Result r = IconFit.fit(model(calls), 1, Journal.NONE);
        assertEquals(IconFit.LADDER.length, calls.size());
        assertEquals(64, r.size);
        assertEquals(30, r.quality);
    }

    @Test
    public void levelsAreConsistent() {
        assertEquals(IconFit.NAMES.length, IconFit.BUDGET.length);
        assertTrue(IconFit.BUDGET[0] < IconFit.BUDGET[1]);
        assertTrue(IconFit.budgetText(0).contains("2048"));
        assertEquals("без ограничения", IconFit.budgetText(2));
    }

    @Test
    public void densityFollowsIconSize() throws Exception {
        for (int[] c : new int[][] {{144, 480}, {96, 320}, {72, 240}}) {
            byte[] arsc = Arsc.build("res/i", c[1], Journal.NONE);
            int at = -1;
            for (int i = 0; i + 4 < arsc.length; i += 2) {
                if (arsc[i] == 1 && arsc[i + 1] == 2 && arsc[i + 2] == 48 && arsc[i + 3] == 0) {
                    at = i;
                }
            }
            assertTrue(at > 0);
            int density = (arsc[at + 34] & 0xff) | (arsc[at + 35] & 0xff) << 8;
            assertEquals(c[1], density);
        }
    }

    @Test
    public void builderPassesDensityToResources() throws Exception {
        byte[] dex = Files.readAllBytes(new File("src/main/assets/t").toPath());
        Journal j = new Journal(null);
        ApkBuilder.build("A", "com.a.b", "1", "<p>x</p>", new byte[] {1, 2, 3}, 96, dex, Signer.create("H2APK"), j);
        assertTrue(j.text().contains("плотность ресурса 320 dpi"));
        assertTrue(j.text().contains("доля иконки в APK"));
    }

    @Test
    public void deflateNeverLosesToStored() throws Exception {
        byte[] dex = Files.readAllBytes(new File("src/main/assets/t").toPath());
        StringBuilder sb = new StringBuilder("<html><body>");
        for (int i = 0; i < 300; i++) {
            sb.append("<div class=\"row\">строка ").append(i % 7).append("</div>\n");
        }
        byte[] small = ApkBuilder.build("A", "com.a.b", "1", "<p>x</p>", new byte[] {1, 2, 3}, dex, Signer.create("H2APK"));
        byte[] big = ApkBuilder.build("A", "com.a.b", "1", sb.toString(), new byte[] {1, 2, 3}, dex, Signer.create("H2APK"));
        assertTrue(big.length < small.length + sb.length() / 4);
    }
}
