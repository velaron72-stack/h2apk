package dev.h2apk;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

final class Outlined extends FrameLayout {
    private final EditText input;
    private final TextView label;
    private final GradientDrawable box;
    private ValueAnimator anim;
    private boolean focused;
    private float lift;
    private float glow;
    private float liftTarget;

    Outlined(Context c, String hint, boolean multiline) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);
        box = Ui.outline(c, Ui.OUTLINE, 1, 4);
        setBackground(box);

        input = new EditText(c);
        input.setBackground(null);
        input.setTextColor(Ui.ON_SURFACE);
        input.setTextSize(multiline ? 12 : 16);
        input.setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16));
        if (multiline) {
            input.setMinLines(8);
            input.setGravity(Gravity.TOP | Gravity.START);
            input.setTypeface(Typeface.MONOSPACE);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        } else {
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        }
        addView(input, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        label = new TextView(c);
        label.setText(hint);
        label.setTextSize(16);
        label.setSingleLine(true);
        label.setTextColor(Ui.OUTLINE);
        label.setBackgroundColor(Ui.SURFACE);
        label.setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = Ui.dp(c, 12);
        addView(label, lp);

        input.setOnFocusChangeListener((v, has) -> {
            focused = has;
            go();
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int d) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int d) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if ((s.length() > 0 || focused ? 1f : 0f) != liftTarget) {
                    go();
                }
            }
        });
    }

    EditText input() {
        return input;
    }

    String text() {
        return input.getText().toString();
    }

    void setText(String s) {
        input.setText(s);
        lift = s.isEmpty() && !focused ? 0 : 1;
        liftTarget = lift;
        paint();
    }

    void setLabel(String s) {
        label.setText(s);
    }

    private void go() {
        final float l0 = lift;
        final float g0 = glow;
        final float l1 = focused || input.length() > 0 ? 1 : 0;
        final float g1 = focused ? 1 : 0;
        liftTarget = l1;
        if (anim != null) {
            anim.cancel();
        }
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(160);
        anim.addUpdateListener(a -> {
            float f = a.getAnimatedFraction();
            lift = l0 + (l1 - l0) * f;
            glow = g0 + (g1 - g0) * f;
            paint();
        });
        anim.start();
    }

    private void paint() {
        int color = Ui.mix(Ui.OUTLINE, Ui.PRIMARY, glow);
        box.setStroke(Math.round(Ui.dp(getContext(), 1) + Ui.dp(getContext(), 1) * glow), color);
        label.setTextColor(color);
        float lh = label.getHeight();
        float rest = Math.min((getHeight() - lh) / 2f, Ui.dp(getContext(), 16));
        float up = -lh / 2f;
        label.setPivotX(0);
        label.setPivotY(lh / 2f);
        label.setTranslationY(rest + (up - rest) * lift);
        float s = 1f - 0.25f * lift;
        label.setScaleX(s);
        label.setScaleY(s);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        paint();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) {
            anim.cancel();
        }
        super.onDetachedFromWindow();
    }
}
