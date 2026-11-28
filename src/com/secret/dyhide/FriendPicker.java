package com.secret.dyhide;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.secret.dyhide.uikit.Cell;
import com.secret.dyhide.uikit.Palette;
import com.secret.dyhide.uikit.Sheet;
import com.secret.dyhide.uikit.Ui;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 联系人多选抽屉：搜索 + 拼音排序 + 已选置顶，iOS 圆圈勾选。 */
class FriendPicker {

    private final Context ctx;
    private final Palette p;
    private final Sheet sheet;
    private final LinearLayout list;
    private final List<String[]> all;
    private final Set<String> chosen = new HashSet<>();
    private final Runnable onClosed;
    private String query = "";

    private FriendPicker(Context ctx, List<String[]> friends, Runnable onClosed) {
        this.ctx = ctx;
        this.p = Palette.of(ctx);
        this.all = friends;
        this.onClosed = onClosed;
        this.sheet = new Sheet(ctx);
        this.sheet.title("选择联系人", "");
        this.list = Ui.v(ctx);
    }

    static void show(Context ctx, Runnable onClosed) {
        List<String[]> friends = MainHook.getFriends();
        if (friends.isEmpty()) {
            com.secret.dyhide.uikit.Dialogs.alert(ctx, "还没有好友数据",
                    "先打开抖音「我 → 互关」列表，让模块把好友池抓下来，再回来选择。");
            return;
        }
        new FriendPicker(ctx, friends, onClosed).build();
    }

    private void build() {
        // 已选集合：从当前隐藏名单反推
        for (String[] f : all) {
            if (MainHook.isUidHidden(f[0])) chosen.add(f[0]);
        }
        sort();

        LinearLayout box = sheet.body();
        box.addView(searchBar());
        box.addView(Cell.spacer(ctx, 6));
        LinearLayout card = Cell.group(ctx, p);
        box.addView(card);
        this.card = card;
        render();
        sheet.setOnDismiss(new Runnable() {
            @Override public void run() {
                List<String[]> out = new ArrayList<>();
                for (String[] f : all) {
                    if (chosen.contains(f[0])) out.add(f);
                }
                MainHook.setHiddenContacts(out);
                if (onClosed != null) onClosed.run();
            }
        });
        sheet.setSubtitle(summary());
        sheet.show();
    }

    private LinearLayout card;

    private String summary() {
        return "已选 " + chosen.size() + " 人 · 共 " + all.size() + " 人";
    }

    private View searchBar() {
        final EditText et = new EditText(ctx);
        et.setHint("搜索昵称");
        et.setSingleLine(true);
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        et.setTextColor(p.t1);
        et.setHintTextColor(p.t2);
        et.setBackground(Ui.round(ctx, p.searchBg, 10f));
        et.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 12), Ui.dp(ctx, 8));
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                query = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                render();
            }
        });
        return et;
    }

    private void sort() {
        final Collator coll = Collator.getInstance(Locale.CHINA);
        Collections.sort(all, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                String an = a.length > 1 && a[1] != null ? a[1] : "";
                String bn = b.length > 1 && b[1] != null ? b[1] : "";
                return coll.compare(an, bn);
            }
        });
    }

    private void render() {
        if (card == null) return;
        card.removeAllViews();
        int shown = 0;
        for (final String[] f : all) {
            String name = f.length > 1 && f[1] != null && !f[1].isEmpty() ? f[1] : f[0];
            if (!query.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(query)) continue;
            Cell.addRow(card, row(f, name), p);
            shown++;
        }
        if (shown == 0) {
            TextView empty = Ui.subtitle(ctx, "没有匹配的联系人", p);
            empty.setGravity(Gravity.CENTER);
            Ui.pad(ctx, empty, 0, 24, 0, 24);
            card.addView(empty);
        }
        if (sheet.isShowing()) sheet.setSubtitle(summary());
    }

    private LinearLayout row(final String[] f, String name) {
        final LinearLayout r = Ui.h(ctx);
        r.setMinimumHeight(Ui.dp(ctx, 46));
        Ui.pad(ctx, r, 14, 8, 14, 8);

        TextView ava = Ui.text(ctx, firstChar(name), 13, 0xFFFFFFFF, true);
        ava.setGravity(Gravity.CENTER);
        ava.setBackground(avatarBg(name));
        r.addView(ava, Ui.lp(Ui.dp(ctx, 30), Ui.dp(ctx, 30)));

        TextView nm = Ui.text(ctx, name, 15.5f, p.t1, false);
        Ui.margins(nm, Ui.dp(ctx, 11), 0, Ui.dp(ctx, 8), 0);
        r.addView(nm, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView chk = new TextView(ctx);
        chk.setGravity(Gravity.CENTER);
        chk.setTextColor(0xFFFFFFFF);
        chk.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
        chk.setMinWidth(Ui.dp(ctx, 22));
        chk.setMinHeight(Ui.dp(ctx, 22));
        paint(chk, chosen.contains(f[0]));
        r.addView(chk, Ui.lp(Ui.dp(ctx, 22), Ui.dp(ctx, 22)));

        r.setClickable(true);
        Ui.ripple(r, p);
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (chosen.contains(f[0])) chosen.remove(f[0]);
                else chosen.add(f[0]);
                paint(chk, chosen.contains(f[0]));
                sheet.setSubtitle(summary());
            }
        });
        return r;
    }

    private void paint(TextView v, boolean sel) {
        if (sel) {
            v.setText("✓");
            v.setBackground(Ui.round(ctx, p.accent, 99f));
        } else {
            v.setText("");
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setStroke(Ui.dp(ctx, 1.5f), p.dark ? 0xFF48484A : 0xFFC7C7CC);
            g.setColor(0x00000000);
            v.setBackground(g);
        }
    }

    private String firstChar(String s) {
        return s == null || s.isEmpty() ? "?" : s.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private GradientDrawable avatarBg(String name) {
        int[] colors = {0xFFB8D8FF, 0xFFFFC9DE, 0xFFC9E7C1, 0xFFE3D2FF, 0xFFFFE0B2};
        int i = Math.abs(name.hashCode()) % colors.length;
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(colors[i]);
        return g;
    }
}
