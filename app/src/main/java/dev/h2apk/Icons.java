package dev.h2apk;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

final class Icons {
    static final int SIZE = 144;

    private Icons() {
    }

    static Bitmap fallback(String name) {
        String t = name.trim();
        String ch = t.isEmpty() ? "A" : new String(Character.toChars(t.codePointAt(0))).toUpperCase(Locale.ROOT);
        float hue = (t.hashCode() & 0x7fffffff) % 360;
        Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.HSVToColor(new float[] {hue, 0.6f, 0.75f}));
        c.drawRoundRect(0, 0, SIZE, SIZE, SIZE * 0.22f, SIZE * 0.22f, p);
        p.setColor(Color.WHITE);
        p.setTextSize(SIZE * 0.55f);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        Paint.FontMetrics m = p.getFontMetrics();
        c.drawText(ch, SIZE / 2f, SIZE / 2f - (m.ascent + m.descent) / 2f, p);
        return b;
    }

    static Bitmap load(ContentResolver cr, Uri u) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = cr.openInputStream(u)) {
            if (in == null) {
                throw new IOException("Не удалось открыть файл");
            }
            BitmapFactory.decodeStream(in, null, o);
        }
        if (o.outWidth <= 0 || o.outHeight <= 0) {
            throw new IOException("Выбранный файл не является изображением");
        }
        int s = 1;
        while (o.outWidth / (s * 2) >= SIZE && o.outHeight / (s * 2) >= SIZE) {
            s *= 2;
        }
        o.inJustDecodeBounds = false;
        o.inSampleSize = s;
        Bitmap b;
        try (InputStream in = cr.openInputStream(u)) {
            if (in == null) {
                throw new IOException("Не удалось открыть файл");
            }
            b = BitmapFactory.decodeStream(in, null, o);
        }
        if (b == null) {
            throw new IOException("Не удалось прочитать изображение");
        }
        int m = Math.min(b.getWidth(), b.getHeight());
        Bitmap sq = Bitmap.createBitmap(b, (b.getWidth() - m) / 2, (b.getHeight() - m) / 2, m, m);
        return Bitmap.createScaledBitmap(sq, SIZE, SIZE, true);
    }

    static IconFit.Result fit(Bitmap src, int budget, Journal j) throws BuildException {
        return IconFit.fit((size, quality) -> {
            Bitmap b = size == src.getWidth() ? src : Bitmap.createScaledBitmap(src, size, size, true);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            Bitmap.CompressFormat f = Build.VERSION.SDK_INT >= 30
                    ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP;
            boolean ok = b.compress(f, quality, o);
            if (b != src) {
                b.recycle();
            }
            if (!ok) {
                throw new BuildException("Не удалось сжать иконку");
            }
            return o.toByteArray();
        }, budget, j);
    }
}
