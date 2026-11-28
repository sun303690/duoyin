package com.secret.dyhide.uikit;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 轻量 UI 工具：不依赖 Material、不依赖任何资源文件。 */
public final class Ui {

    private Ui() {}

    public static float dens(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    public static int dp(Context c, float v) {
        return (int) (v * dens(c) + 0.5f);
    }

    public static Drawable round(Context c, int color, float radDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        float r = dp(c, radDp);
        g.setCornerRadius(r);
        return g;
    }

    public static Drawable roundTop(Context c, int color, float radDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        float r = dp(c, radDp);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif",
                Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView title(Context c, CharSequence s, Palette p) {
        return text(c, s, 15.5f, p.t1, false);
    }

    public static TextView subtitle(Context c, CharSequence s, Palette p) {
        TextView t = text(c, s, 12f, p.t2, false);
        t.setLineSpacing(dp(c, 1.5f), 1f);
        return t;
    }

    public static TextView header(Context c, CharSequence s, Palette p) {
        TextView t = text(c, s, 12.5f, p.t2, false);
        t.setAllCaps(false);
        t.setLetterSpacing(0.045f);
        t.setPadding(dp(c, 6), dp(c, 18), dp(c, 6), dp(c, 7));
        return t;
    }

    public static View hair(Context c, Palette p) {
        View v = new View(c);
        v.setBackgroundColor(p.sep);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        v.setLayoutParams(lp);
        return v;
    }

    /** 行点击水波纹（API 23+ 用 foreground，不覆盖已有背景） */
    public static void ripple(View v, Palette p) {
        try {
            ColorStateList cl = ColorStateList.valueOf(
                    p.dark ? 0x22FFFFFF : 0x14000000);
            RippleDrawable rd = new RippleDrawable(cl, null, null);
            v.setForeground(rd);
        } catch (Throwable ignored) {
        }
    }

    public static LinearLayout v(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout h(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static void pad(View v, int l, int t, int r, int b) {
        v.setPadding(l, t, r, b);
    }

    public static void pad(Context c, View v, float l, float t, float r, float b) {
        v.setPadding(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
    }

    public static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams raw = v.getLayoutParams();
        if (!(raw instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) raw;
        lp.leftMargin = l;
        lp.topMargin = t;
        lp.rightMargin = r;
        lp.bottomMargin = b;
        v.setLayoutParams(lp);
    }
}
