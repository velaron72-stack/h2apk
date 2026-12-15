package dev.h2apk;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static final int PRIMARY = 0xFF6750A4;
    static final int ON_SURFACE = 0xFF1C1B1F;
    static final int VARIANT = 0xFF49454F;
    static final int OUTLINE = 0xFF79747E;
    static final int SURFACE = 0xFFFFFBFE;
    static final int ERROR = 0xFFB3261E;
    static final int OK = 0xFF2E7D32;

    private Ui() {
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable outline(Context c, int color, float strokeDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, strokeDp)), color);
        return g;
    }

    static GradientDrawable fill(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static Button button(Context c, String text, int color, float strokeDp) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setPadding(dp(c, 24), 0, dp(c, 24), 0);
        skin(c, b, color, strokeDp, Color.TRANSPARENT);
        return b;
    }

    static void skin(Context c, Button b, int color, float strokeDp, int fill) {
        b.setTextColor(color);
        GradientDrawable shape = outline(c, color, strokeDp, 100);
        shape.setColor(fill);
        GradientDrawable mask = fill(c, Color.BLACK, 100);
        ColorStateList ripple = ColorStateList.valueOf((color & 0x00FFFFFF) | 0x22000000);
        b.setBackground(new RippleDrawable(ripple, shape, mask));
    }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h, float topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(c, topDp);
        return p;
    }

    static LinearLayout.LayoutParams wide(Context c, float topDp) {
        return lp(c, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, topDp);
    }

    static int mix(int a, int b, float f) {
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f);
        return Color.rgb(r, g, bl);
    }
}
