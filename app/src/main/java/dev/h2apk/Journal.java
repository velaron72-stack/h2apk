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
    private long last;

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
        String line;
        synchronized (this) {
            long delta = ms - last;
            last = ms;
            line = String.format(Locale.ROOT, "[%4d мс +%d] %-8s %s", ms, delta, tag, msg);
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

    static String trace(Throwable t, int frames) {
        StringBuilder sb = new StringBuilder();
        int depth = 0;
        for (Throwable c = t; c != null && depth < 4; c = c.getCause(), depth++) {
            sb.append(depth == 0 ? "" : "\n  причина: ").append(c.getClass().getName());
            if (c.getMessage() != null) {
                sb.append(": ").append(clip(c.getMessage(), 200));
            }
            StackTraceElement[] st = c.getStackTrace();
            for (int i = 0; i < Math.min(frames, st.length); i++) {
                sb.append("\n    at ").append(st[i]);
            }
        }
        return sb.toString();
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
