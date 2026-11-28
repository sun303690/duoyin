package com.secret.dyhide.uikit;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** iOS 风格居中弹窗：alert / 文本输入。 */
public final class Dialogs {

    public interface Callback {
        void run(String text);
    }

    private Dialogs() {}

    private static Dialog base(Context c, Palette p, LinearLayout card) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout wrap = Ui.v(c);
        wrap.setPadding(Ui.dp(c, 24), 0, Ui.dp(c, 24), 0);
        wrap.addView(card);
        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.4f;
            lp.gravity = Gravity.CENTER;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        return d;
    }

    private static LinearLayout card(Context c, Palette p) {
        LinearLayout card = Ui.v(c);
        card.setBackground(Ui.round(c, p.card, 14f));
        return card;
    }

    private static View buttons(Context c, final Palette p, String[] texts, final Dialog[] holder,
                               final Callback[] cbs) {
        LinearLayout bar = Ui.h(c);
        bar.setBackgroundColor(0x00000000);
        bar.addView(Ui.hair(c, p), Ui.lp(0, 1, 1f));
        LinearLayout row = Ui.h(c);
        row.setMinimumHeight(Ui.dp(c, 44));
        for (int i = 0; i < texts.length; i++) {
            final int idx = i;
            TextView b = Ui.text(c, texts[i], 16, i == texts.length - 1 ? p.accent : p.t2, i == texts.length - 1);
            b.setGravity(Gravity.CENTER);
            b.setClickable(true);
            Ui.ripple(b, p);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (holder[0] != null) holder[0].dismiss();
                    if (cbs[idx] != null && cbs[idx] != null) cbs[idx].run(null);
                }
            });
            if (i > 0) {
                View sep = Ui.hair(c, p);
                sep.setLayoutParams(Ui.lp(1, Ui.dp(c, 44)));
                row.addView(sep);
            }
            row.addView(b, Ui.lp(0, Ui.dp(c, 44), 1f));
        }
        LinearLayout out = Ui.v(c);
        out.addView(Ui.hair(c, p));
        out.addView(row);
        return out;
    }

    /** 长文本查看（日志用）：等宽字体 + 可选中 + 一键复制 */
    public static void longText(Context c, String title, String body) {
        final Palette p = Palette.of(c);
        final Sheet s = new Sheet(c);
        final String text = body == null ? "(空)" : body;
        s.title(title, text.length() + " 字符");

        TextView copy = Ui.text(c, "复制全部", 15, p.accent, true);
        Ui.pad(c, copy, 14, 8, 14, 8);
        copy.setClickable(true);
        Ui.ripple(copy, p);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            c.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("dyhide", text));
                    android.widget.Toast.makeText(c, "已复制", android.widget.Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            }
        });
        LinearLayout card = Cell.group(c, p);
        Cell.addRow(card, copy, p);
        s.body().addView(card);

        TextView tv = Ui.text(c, text, 11.5f, p.t1, false);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        tv.setLineSpacing(Ui.dp(c, 1.2f), 1f);
        LinearLayout box = Ui.v(c);
        box.setBackground(Ui.round(c, p.card, 12f));
        Ui.pad(c, box, 12, 12, 12, 12);
        box.addView(tv);
        s.body().addView(Cell.spacer(c, 8));
        s.body().addView(box);
        s.show();
    }

    public static void alert(Context c, String title, String msg) {
        Palette p = Palette.of(c);
        LinearLayout card = card(c, p);
        if (title != null && title.length() > 0) {
            TextView t = Ui.text(c, title, 17, p.t1, true);
            t.setGravity(Gravity.CENTER);
            Ui.pad(c, t, 16, 18, 16, 4);
            card.addView(t);
        }
        if (msg != null && msg.length() > 0) {
            TextView m = Ui.text(c, msg, 13, p.t2, false);
            m.setGravity(Gravity.CENTER);
            m.setLineSpacing(Ui.dp(c, 2), 1f);
            Ui.pad(c, m, 16, 6, 16, 18);
            card.addView(m);
        }
        final Dialog[] holder = new Dialog[1];
        card.addView(buttons(c, p, new String[]{"好"}, holder, new Callback[]{null}));
        holder[0] = base(c, p, card);
        holder[0].show();
    }

    public static void confirm(Context c, String title, String msg, String okText, final Runnable onOk) {
        Palette p = Palette.of(c);
        LinearLayout card = card(c, p);
        TextView t = Ui.text(c, title, 17, p.t1, true);
        t.setGravity(Gravity.CENTER);
        Ui.pad(c, t, 16, 18, 16, 4);
        card.addView(t);
        if (msg != null && msg.length() > 0) {
            TextView m = Ui.text(c, msg, 13, p.t2, false);
            m.setGravity(Gravity.CENTER);
            m.setLineSpacing(Ui.dp(c, 2), 1f);
            Ui.pad(c, m, 16, 6, 16, 18);
            card.addView(m);
        }
        final Dialog[] holder = new Dialog[1];
        Callback yes = new Callback() {
            @Override public void run(String s) { if (onOk != null) onOk.run(); }
        };
        card.addView(buttons(c, p, new String[]{"取消", okText}, holder, new Callback[]{null, yes}));
        holder[0] = base(c, p, card);
        holder[0].show();
    }

    /** 文本 / 数字输入 */
    public static void input(Context c, String title, String hint, String def,
                             boolean numeric, final Callback cb) {
        final Palette p = Palette.of(c);
        LinearLayout card = card(c, p);
        TextView t = Ui.text(c, title, 17, p.t1, true);
        t.setGravity(Gravity.CENTER);
        Ui.pad(c, t, 16, 18, 16, 10);
        card.addView(t);

        final EditText et = new EditText(c);
        et.setText(def == null ? "" : def);
        et.setHint(hint == null ? "" : hint);
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        et.setTextColor(p.t1);
        et.setHintTextColor(p.t2);
        et.setSingleLine(true);
        et.setBackground(Ui.round(c, p.searchBg, 10f));
        Ui.pad(c, et, 10, 8, 10, 8);
        if (numeric) et.setInputType(InputType.TYPE_CLASS_NUMBER);
        LinearLayout box = Ui.v(c);
        box.setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 16), 14);
        box.addView(et);
        card.addView(box);

        final Dialog[] holder = new Dialog[1];
        Callback yes = new Callback() {
            @Override public void run(String s) {
                if (cb != null) cb.run(et.getText() == null ? "" : et.getText().toString());
            }
        };
        card.addView(buttons(c, p, new String[]{"取消", "确定"}, holder, new Callback[]{null, yes}));
        holder[0] = base(c, p, card);
        holder[0].show();
        et.requestFocus();
    }
}
