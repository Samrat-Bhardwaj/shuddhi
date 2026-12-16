package app.shuddhi;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared palette + helpers. Quiet dark theme with a single warm accent. */
final class Ui {
    static final int BG = 0xFF0D0D0F;
    static final int SURFACE = 0xFF17171A;
    static final int LINE = 0xFF2A2A2E;
    static final int TEXT = 0xFFF3F1EC;
    static final int MUTED = 0xFF8C8A85;
    static final int ACCENT = 0xFFD4B483;   // soft gold
    static final int DELETE = 0xFFE5534B;
    static final int KEEP = 0xFF57AB5A;

    static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    static final Typeface SANS = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);

    static int dp(Activity a, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics());
    }

    static TextView text(Activity a, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Small letter-spaced uppercase label. */
    static TextView eyebrow(Activity a, String s, int color) {
        TextView t = text(a, s.toUpperCase(), 11, color, MEDIUM);
        t.setLetterSpacing(0.18f);
        return t;
    }

    static GradientDrawable rect(int fill, int strokeColor, Activity a, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(a, radiusDp));
        if (strokeColor != 0) g.setStroke(dp(a, 1), strokeColor);
        return g;
    }

    /** Full-width pill button. filled=true -> solid, else outlined. */
    static TextView pill(Activity a, String s, int color, boolean filled) {
        TextView t = text(a, s, 15, filled ? BG : color, MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setLetterSpacing(0.02f);
        int p = dp(a, 15);
        t.setPadding(p, p, p, p);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(a, 100));
        if (filled) g.setColor(color);
        else { g.setColor(0); g.setStroke(dp(a, 1), color); }
        t.setBackground(g);
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h, int topMarginPx) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.topMargin = topMarginPx;
        return l;
    }

    static void pressFeedback(View v) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.97f).scaleY(0.97f).alpha(0.85f).setDuration(80).start(); break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).start(); break;
            }
            return false; // let the click through
        });
    }
}
