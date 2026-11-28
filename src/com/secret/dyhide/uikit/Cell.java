package com.secret.dyhide.uikit;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** iOS 分组列表（grouped inset list）的行与容器。 */
public final class Cell {

    private Cell() {}

    /** 圆角卡片容器，往里 addRow 会自动补分隔线 */
    public static LinearLayout group(Context c, Palette p) {
        LinearLayout g = Ui.v(c);
        g.setBackground(Ui.round(c, p.card, 12f));
        g.setClipToOutline(false);
        return g;
    }

    public static void addRow(LinearLayout group, View row, Palette p) {
        if (group.getChildCount() > 0) {
            Context c = group.getContext();
            View hair = Ui.hair(c, p);
            LinearLayout wrap = Ui.v(c);
            wrap.addView(hair, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            Ui.margins(hair, Ui.dp(c, 15), 0, 0, 0);
            group.addView(wrap, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        group.addView(row);
    }

    /** 通用行：标题 + 可选副标题 + 右侧插槽 + 可选箭头 */
    public static LinearLayout row(Context c, Palette p, CharSequence title, CharSequence sub,
                                   View trailing, boolean chevron, View.OnClickListener click) {
        LinearLayout row = Ui.h(c);
        row.setMinimumHeight(Ui.dp(c, 46));
        Ui.pad(c, row, 14, 9, 14, 9);

        LinearLayout col = Ui.v(c);
        row.addView(col, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(Ui.title(c, title, p));
        if (sub != null && sub.length() > 0) {
            TextView s = Ui.subtitle(c, sub, p);
            Ui.margins(s, 0, Ui.dp(c, 3), 0, 0);
            col.addView(s);
        }
        if (trailing != null) {
            row.addView(trailing, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (chevron) {
            TextView ch = Ui.text(c, "›", 16, p.dark ? 0xFF48484A : 0xFFC4C4C6, true);
            Ui.margins(ch, Ui.dp(c, 7), 0, 0, 0);
            row.addView(ch);
        }
        if (click != null) {
            row.setClickable(true);
            Ui.ripple(row, p);
            row.setOnClickListener(click);
        }
        return row;
    }

    /** 开关行 */
    public static LinearLayout switchRow(Context c, Palette p, CharSequence title, CharSequence sub,
                                         boolean checked, Toggle.OnChange cb) {
        Toggle t = new Toggle(c, p);
        t.setChecked(checked);
        t.setOnChange(cb);
        return row(c, p, title, sub, t, false, null);
    }

    public static TextView chip(Context c, Palette p, String text) {
        TextView t = Ui.text(c, text, 12, p.accent, true);
        t.setBackground(Ui.round(c, p.chipBg, 99f));
        Ui.pad(c, t, 10, 5, 10, 5);
        return t;
    }

    public static TextView value(Context c, Palette p, String text) {
        return Ui.text(c, text, 15, p.t2, false);
    }

    /** 小标题（分组头） */
    public static TextView section(Context c, Palette p, String text) {
        return Ui.header(c, text, p);
    }

    /** 顶部大标题 */
    public static TextView bigTitle(Context c, Palette p, String text) {
        TextView t = Ui.text(c, text, 29, p.t1, true);
        t.setLetterSpacing(-0.02f);
        return t;
    }

    public static View spacer(Context c, int hDp) {
        View v = new View(c);
        v.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, hDp)));
        return v;
    }

    public static LinearLayout badge(Context c, Palette p, String text, int color) {
        LinearLayout l = Ui.h(c);
        View dot = new View(c);
        dot.setBackground(Ui.round(c, color, 99f));
        l.addView(dot, Ui.lp(Ui.dp(c, 9), Ui.dp(c, 9)));
        TextView t = Ui.text(c, text, 12, p.t2, false);
        Ui.margins(t, Ui.dp(c, 6), 0, 0, 0);
        l.addView(t);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
}
