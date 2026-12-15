package dev.h2apk;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class Snake extends View {
    static final int IDLE = 0;
    static final int RUN = 1;
    static final int DONE = 2;
    static final int FAIL = 3;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private ValueAnimator loop;
    private ValueAnimator settle;
    private int state = IDLE;
    private float t;
    private float head;
    private float tail;
    private float flat;
    private int color = Ui.PRIMARY;

    Snake(Context c) {
        super(c);
        float w = Ui.dp(c, 4);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setStrokeWidth(w);
        track.setColor(Ui.PRIMARY);
        track.setAlpha(0x33);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeWidth(w);
    }

    private static float ease(float x) {
        float c = Math.max(0f, Math.min(1f, x));
        return c * c * (3f - 2f * c);
    }

    void setState(int s) {
        stopAll();
        state = s;
        if (s == RUN) {
            color = Ui.PRIMARY;
            flat = 0;
            loop = ValueAnimator.ofFloat(0, 1);
            loop.setDuration(1900);
            loop.setRepeatCount(ValueAnimator.INFINITE);
            loop.setInterpolator(new LinearInterpolator());
            loop.addUpdateListener(a -> {
                t = a.getAnimatedFraction();
                head = ease(t / 0.7f);
                tail = ease((t - 0.3f) / 0.7f);
                invalidate();
            });
            loop.start();
        } else if (s == DONE || s == FAIL) {
            color = s == DONE ? Ui.OK : Ui.ERROR;
            final float h0 = head;
            final float t0 = tail;
            final float f0 = flat;
            settle = ValueAnimator.ofFloat(0, 1);
            settle.setDuration(500);
            settle.addUpdateListener(a -> {
                float f = ease(a.getAnimatedFraction());
                head = h0 + (1 - h0) * f;
                tail = t0 * (1 - f);
                flat = f0 + (1 - f0) * f;
                invalidate();
            });
            settle.start();
        } else {
            head = 0;
            tail = 0;
            flat = 0;
            invalidate();
        }
    }

    private void stopAll() {
        if (loop != null) {
            loop.cancel();
            loop = null;
        }
        if (settle != null) {
            settle.cancel();
            settle = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAll();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(View.MeasureSpec.getSize(wSpec), Ui.dp(getContext(), 20));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float pad = Ui.dp(getContext(), 4);
        float cy = getHeight() / 2f;
        float x0 = pad;
        float usable = getWidth() - 2 * pad;
        canvas.drawLine(x0, cy, x0 + usable, cy, track);
        if (state == IDLE) {
            return;
        }
        float a = Ui.dp(getContext(), 5) * (1f - flat);
        float lambda = Ui.dp(getContext(), 30);
        float phase = state == RUN ? t * 6.2831855f * 4f : 0f;
        float from = x0 + tail * usable;
        float to = x0 + head * usable;
        if (to - from < 0.5f) {
            return;
        }
        float step = Ui.dp(getContext(), 2);
        path.reset();
        path.moveTo(from, cy + a * (float) Math.sin(6.2831855f * (from - x0) / lambda - phase));
        for (float x = from + step; x < to; x += step) {
            path.lineTo(x, cy + a * (float) Math.sin(6.2831855f * (x - x0) / lambda - phase));
        }
        path.lineTo(to, cy + a * (float) Math.sin(6.2831855f * (to - x0) / lambda - phase));
        line.setColor(color);
        canvas.drawPath(path, line);
    }
}
