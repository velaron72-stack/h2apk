package dev.h2apk;

import java.util.Locale;

final class Journal {
    interface Sink {
        void line(String s);
    }

    static final Journal NONE = new Journal(null, false);

    private final Sink sink;
    private final boolean on;
    private final StringBuilder text = new StringBuilder();
    private final long t0 = System.nanoTime();

    Journal(Sink sink) {
        this(sink, true);
    }

    private Journal(Sink sink, boolean on) {
        this.sink = sink;
        this.on = on;
    }

    void d(String tag, String msg) {
        if (!on) {
            return;
        }
        long ms = (System.nanoTime() - t0) / 1000000L;
        String line = String.format(Locale.ROOT, "[%4d мс] %-8s %s", ms, tag, msg);
        synchronized (this) {
            text.append(line).append('\n');
        }
        if (sink != null) {
            sink.line(line);
        }
    }

    void f(String tag, String fmt, Object... args) {
        if (on) {
            d(tag, String.format(Locale.ROOT, fmt, args));
        }
    }

    synchronized String text() {
        return text.toString();
    }

    long elapsedMs() {
        return (System.nanoTime() - t0) / 1000000L;
    }

    static String hex(byte[] d) {
        return hex(d, d.length);
    }

    static String hex(byte[] d, int max) {
        StringBuilder sb = new StringBuilder();
        int n = Math.min(d.length, max);
        for (int i = 0; i < n; i++) {
            sb.append(Character.forDigit((d[i] >> 4) & 15, 16)).append(Character.forDigit(d[i] & 15, 16));
        }
        if (n < d.length) {
            sb.append('…');
        }
        return sb.toString();
    }

    static String clip(String s, int max) {
        String one = s.replace("\n", "\\n").replace("\r", "\\r");
        return one.length() <= max ? one : one.substring(0, max) + "…";
    }
}
