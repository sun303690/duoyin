package com.secret.dyhide;

import com.secret.dyhide.bridge.*;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.secret.dyhide.uikit.Cell;
import com.secret.dyhide.uikit.Dialogs;
import com.secret.dyhide.uikit.Palette;
import com.secret.dyhide.uikit.Sheet;
import com.secret.dyhide.uikit.Toggle;
import com.secret.dyhide.uikit.Ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 抖音内设置面板（iOS / Cupertino 风格，v14）。
 * 触发方式不变：任意输入框输入 #dy。开关即改即存，关闭面板不再有「保存」按钮。
 */
public class InAppPanel {

    /** key, 标题, 副标题, 是否 feature 集合成员 */
    private static final String[][] ITEMS = {
            {"session", "隐藏会话", "消息页会话列表按名单过滤", "1"},
            {"topbar", "隐藏顶部头像条", "整条「在线好友」栏", "0"},
            {"interact", "隐藏互动消息", "点赞、来访等通知", "0"},
            {"search", "隐藏搜索结果", "IM 搜索与「更多聊天」", "1"},
            {"blockEnter", "禁止进入聊天页 / 主页", "点到隐藏联系人时直接拦截", "0"},
            {"notifyMask", "屏蔽消息提醒", "应用内横幅不弹，标题显示红点", "0"},
            {"share", "隐藏分享面板联系人", "视频 / 直播分享面板与头像条", "1"},
            {"invite", "隐藏一起看邀请", "「一起看」邀请面板", "1"},
            {"relation", "隐藏关注 / 粉丝 / 互关", "四个关系列表与粉丝搜索", "1"},
            {"visitor", "隐藏访客记录", "主页顶部「访客」入口", "0"},
            {"cleanStorage", "隐藏聊天记录管理页", "「清理缓存 → 聊天记录」", "0"},
            {"tempDisplay", "长按临时显示", "长按消息页标题恢复，本次会话有效", "0"},
    };

    private static final String[] SEC_IM = {"session", "topbar", "interact", "search", "blockEnter", "notifyMask"};
    private static final String[] SEC_VIDEO = {"share", "invite"};
    private static final String[] SEC_PROFILE = {"relation", "visitor", "cleanStorage"};

    private final Context ctx;
    private final Palette p;
    private final Sheet sheet;
    private final Map<String, Boolean> on = new HashMap<>();
    private final Map<String, Toggle> toggles = new HashMap<>();
    private TextView stats;
    private Toggle master;

    private InAppPanel(Context ctx) {
        this.ctx = ctx;
        this.p = Palette.of(ctx);
        this.sheet = new Sheet(ctx);
        this.sheet.title("dyhide", "适配中…");
    }

    public static void show(Context ctx) {
        try { RtLog.flush(); } catch (Throwable ignored) {
        }
        try {
            new InAppPanel(ctx).build();
        } catch (Throwable t) {
            com.secret.dyhide.bridge.Xp.log("XProHideContacts: panel failed " + t);
            try {
                Toast.makeText(ctx, "面板打开失败：" + t, Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------------------------------------------------------------- state

    private boolean on(String key) {
        Boolean b = on.get(key);
        return b != null && b;
    }

    private void put(String key, boolean v) {
        on.put(key, v);
    }

    private boolean feature(String key) {
        return MainHook.isFeatureOn(key);
    }

    private void loadState() {
        put("master", MainHook.isEnabled());
        put("topbar", MainHook.isTopbarHidden());
        put("visitor", MainHook.isVisitorHidden());
        put("interact", MainHook.isInteractHidden());
        put("blockEnter", MainHook.isBlockEnterHidden());
        put("notifyMask", MainHook.isNotifyMaskEnabled());
        put("cleanStorage", MainHook.isCleanStorageHidden());
        put("tempDisplay", MainHook.isTempDisplayEnabled());
        boolean news = MainHook.isFeatureOn("session");
        put("session", news);
        put("search", feature("search"));
        put("share", feature("share"));
        put("invite", feature("invite"));
        put("relation", feature("relation"));
    }

    /** 把界面上的所有值一次性写盘（对齐原面板 commitAll 的语义） */
    private void commit() {
        List<String> feats = new ArrayList<>();
        for (String[] it : ITEMS) {
            if ("1".equals(it[3]) && on(it[0])) feats.add(it[0]);
        }
        boolean ok;
        MainHook.beginBatch();
        try {
            MainHook.setTopbarHidden(on("topbar"));
            MainHook.setVisitorHidden(on("visitor"));
            MainHook.setInteractHidden(on("interact"));
            MainHook.setBlockEnterHidden(on("blockEnter"));
            MainHook.setCleanStorageHidden(on("cleanStorage"));
            MainHook.setNotifyMaskEnabled(on("notifyMask"));
            MainHook.setTempDisplayEnabled(on("tempDisplay"));
        } finally {
            MainHook.endBatch();
        }
        ok = MainHook.saveAll(ctx, on("master"), feats,
                on("topbar"), on("visitor"), on("interact"),
                on("blockEnter"), on("cleanStorage"), MainHook.isProfileEntryEnabled());
        if (!ok) toast("保存失败：当前不是抖音主进程");
        refreshStats();
    }

    private void refreshStats() {
        if (stats == null) return;
        stats.setText("已隐藏 " + MainHook.hiddenCount() + " 人 · 好友池 "
                + MainHook.getFriends().size() + " 人"
                + (MainHook.isTempPaused() ? " · 临时显示中" : ""));
    }

    private void toast(String s) {
        try {
            Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ UI

    private void build() {
        loadState();
        LinearLayout body = sheet.body();
        body.addView(heroCard());
        body.addView(Cell.section(ctx, p, "名单"));
        body.addView(nameListCard());

        body.addView(Cell.section(ctx, p, "消息列表"));
        body.addView(group(SEC_IM));

        body.addView(Cell.section(ctx, p, "视频与分享"));
        body.addView(group(SEC_VIDEO));

        body.addView(Cell.section(ctx, p, "主页"));
        body.addView(profileGroup());

        body.addView(Cell.section(ctx, p, "侧边栏"));
        body.addView(sidebarCard());

        body.addView(Cell.section(ctx, p, "AI"));
        try {
            body.addView(com.secret.dyhide.ai.AiPanel.card(ctx, p));
        } catch (Throwable t) {
            body.addView(Ui.subtitle(ctx, "AI 区块加载失败: " + t, p));
        }

        body.addView(Cell.section(ctx, p, "诊断"));
        body.addView(diagCard());

        sheet.setSubtitle(hostLabel());
        refreshStats();
        sheet.show();
    }

    private String hostLabel() {
        String v = "";
        try {
            v = ctx.getPackageManager().getPackageInfo(
                    "com.ss.android.ugc.aweme", 0).versionName;
        } catch (Throwable ignored) {
        }
        int n = 0;
        for (String[] it : ITEMS) if (on(it[0])) n++;
        return (v.isEmpty() ? "适配中" : "抖音 " + v) + " · 已开启 " + n + " 项";
    }

    private LinearLayout heroCard() {
        LinearLayout card = Ui.h(ctx);
        card.setBackground(Ui.round(ctx, p.card, 12f));
        Ui.pad(ctx, card, 14, 13, 14, 13);

        LinearLayout logo = Ui.v(ctx);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(Ui.round(ctx, 0xFFF0D5E4, 9f));
        TextView lg = Ui.text(ctx, "dy", 14, 0xFFFFFFFF, true);
        logo.addView(lg);
        card.addView(logo, Ui.lp(Ui.dp(ctx, 38), Ui.dp(ctx, 38)));

        LinearLayout col = Ui.v(ctx);
        Ui.margins(col, Ui.dp(ctx, 12), 0, Ui.dp(ctx, 8), 0);
        card.addView(col, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(Ui.text(ctx, "启用隐藏", 15.5f, p.t1, true));
        stats = Ui.subtitle(ctx, "", p);
        Ui.margins(stats, 0, Ui.dp(ctx, 3), 0, 0);
        col.addView(stats);

        master = new Toggle(ctx, p);
        master.setChecked(on("master"));
        master.setOnChange(new Toggle.OnChange() {
            @Override public void onChange(Toggle t, boolean checked) {
                put("master", checked);
                commit();
            }
        });
        card.addView(master);
        return card;
    }

    /** 名单：隐藏的联系人 + 临时显示时长 */
    private LinearLayout nameListCard() {
        LinearLayout g = Cell.group(ctx, p);
        final TextView count = Cell.chip(ctx, p, MainHook.hiddenCount() + " 人");
        View.OnClickListener open = new View.OnClickListener() {
            @Override public void onClick(View v) {
                FriendPicker.show(ctx, new Runnable() {
                    @Override public void run() {
                        count.setText(MainHook.hiddenCount() + " 人");
                        refreshStats();
                    }
                });
            }
        };
        Cell.addRow(g, Cell.row(ctx, p, "隐藏的联系人",
                summaryNames(), count, true, open), p);

        String delay = MainHook.getLongPressDelay() + " ms";
        Cell.addRow(g, Cell.row(ctx, p, "长按时长", "长按消息页标题的判定时间", 
                Cell.value(ctx, p, delay), true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dialogs.input(ctx, "长按时长（毫秒）", "例如 500", 
                        String.valueOf(MainHook.getLongPressDelay()), true,
                        new Dialogs.Callback() {
                    @Override public void run(String s) {
                        int ms = 500;
                        try { ms = Integer.parseInt(s.trim()); } catch (Throwable ignored) {}
                        if (ms < 150) ms = 150;
                        if (ms > 3000) ms = 3000;
                        MainHook.setLongPressOptions(ms, MainHook.getTempTipOn(), MainHook.getTempTipOff());
                        toast("已设为 " + ms + " ms");
                    }
                });
            }
        }), p);
        return g;
    }

    private String summaryNames() {
        List<String[]> f = MainHook.getFriends();
        if (MainHook.hiddenCount() == 0) return "未选择";
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (String[] x : f) {
            if (x.length > 1 && x[1] != null && !x[1].isEmpty()) {
                if (MainHook.isUidHidden(x[0])) {
                    if (shown > 0) sb.append("、");
                    sb.append(x[1]);
                    if (++shown >= 3) { sb.append(" 等"); break; }
                }
            }
        }
        return sb.length() == 0 ? ("已选 " + MainHook.hiddenCount() + " 人") : sb.toString();
    }

    private LinearLayout group(String[] keys) {
        LinearLayout g = Cell.group(ctx, p);
        for (String key : keys) {
            final String k = key;
            String[] meta = meta(k);
            if (meta == null) continue;
            boolean cur = on(k);
            LinearLayout row = Cell.switchRow(ctx, p, meta[0], meta[1], cur,
                    new Toggle.OnChange() {
                @Override public void onChange(Toggle t, boolean checked) {
                    put(k, checked);
                    toggles.put(k, t);
                    commit();
                }
            });
            Cell.addRow(g, row, p);
        }
        return g;
    }

    private LinearLayout profileGroup() {
        LinearLayout g = Cell.group(ctx, p);
        for (String key : SEC_PROFILE) {
            final String k = key;
            String[] meta = meta(k);
            if (meta == null) continue;
            Cell.addRow(g, Cell.switchRow(ctx, p, meta[0], meta[1], on(k),
                    new Toggle.OnChange() {
                @Override public void onChange(Toggle t, boolean checked) {
                    put(k, checked);
                    commit();
                }
            }), p);
        }
        // 主页卡片入口 / 标签：子选择器
        Cell.addRow(g, Cell.row(ctx, p, "隐藏主页卡片入口",
                pickSummary(MainHook.getProfileEntryNameList(),
                        MainHook.getDiscoveredProfileEntryKeys().size(), "入口"),
                null, true, new View.OnClickListener() {
            @Override public void onClick(View v) { pickEntries(); }
        }), p);
        Cell.addRow(g, Cell.row(ctx, p, "隐藏主页标签",
                pickSummary(MainHook.getProfileTabNameList(),
                        MainHook.getDiscoveredProfileTabKeys().size(), "标签"),
                null, true, new View.OnClickListener() {
            @Override public void onClick(View v) { pickTabs(); }
        }), p);
        return g;
    }

    private String pickSummary(List<String> chosen, int discovered, String unit) {
        if (chosen != null && !chosen.isEmpty()) return "已选 " + chosen.size() + " 个";
        if (discovered > 0) return "可勾选 " + discovered + " 个" + unit;
        return "先在「我」页刷新后再试";
    }

    private LinearLayout sidebarCard() {
        LinearLayout g = Cell.group(ctx, p);
        Cell.addRow(g, Cell.row(ctx, p, "左侧「我」页侧滑栏",
                namesSummary(MainHook.getSidebarHideNameList()), null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                editNames("左侧侧滑栏入口", MainHook.getSidebarHideNameList(),
                        new NameSink() {
                    @Override public void save(List<String> v) {
                        MainHook.setSidebarHideEnabled(!v.isEmpty());
                        MainHook.setSidebarHideNames(v);
                    }
                });
            }
        }), p);
        Cell.addRow(g, Cell.row(ctx, p, "右侧首页侧滑栏",
                namesSummary(MainHook.getSidebarHideRightNameList()), null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                editNames("右侧侧滑栏入口", MainHook.getSidebarHideRightNameList(),
                        new NameSink() {
                    @Override public void save(List<String> v) {
                        MainHook.setSidebarHideRightEnabled(!v.isEmpty());
                        MainHook.setSidebarHideRightNames(v);
                    }
                });
            }
        }), p);
        return g;
    }

    private String namesSummary(List<String> names) {
        if (names == null || names.isEmpty()) return "未设置（点此编辑名称，逗号分隔）";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size() && i < 3; i++) {
            if (i > 0) sb.append("、");
            sb.append(names.get(i));
        }
        if (names.size() > 3) sb.append(" 等 ").append(names.size()).append(" 项");
        return sb.toString();
    }

    interface NameSink {
        void save(List<String> v);
    }

    private void editNames(String title, List<String> cur, final NameSink sink) {
        StringBuilder sb = new StringBuilder();
        if (cur != null) {
            for (int i = 0; i < cur.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append(cur.get(i));
            }
        }
        Dialogs.input(ctx, title, "观看历史,钱包,订单", sb.toString(), false,
                new Dialogs.Callback() {
            @Override public void run(String s) {
                List<String> out = new ArrayList<>();
                for (String x : s.split("[,，\\s]+")) {
                    String t = x.trim();
                    if (!t.isEmpty()) out.add(t);
                }
                sink.save(out);
                toast(out.isEmpty() ? "已清空" : "已保存 " + out.size() + " 项");
            }
        });
    }

    private LinearLayout diagCard() {
        LinearLayout g = Cell.group(ctx, p);
        Cell.addRow(g, Cell.row(ctx, p, "重新适配检测",
                "抖音升级后类名变了就先跑这个", null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    MainHook.requestRecheck(ctx);
                    toast("已请求重新检测");
                } catch (Throwable t) {
                    toast("请求失败：" + t);
                }
            }
        }), p);
        Cell.addRow(g, Cell.row(ctx, p, "查看日志",
                "hooklog / adapt_log / dexmap，可直接复制", null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                String body = "目录: " + DyPaths.displayDir() + "\n落点: " + DyPaths.locationNote()
                        + "\n\n===== hooklog.txt =====\n" + DexClassMap.readHookLog()
                        + "\n===== adapt_log.txt（尾 120 行）=====\n" + tail(DexClassMap.readHistory(), 120)
                        + "\n===== dexmap.txt =====\n" + DexClassMap.readMap();
                com.secret.dyhide.uikit.Dialogs.longText(ctx, "运行日志", body);
            }
        }), p);
        Cell.addRow(g, Cell.row(ctx, p, "导出日志到 Download",
                "一次性打包全部诊断信息", null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String msg;
                try {
                    msg = CompatCheck.exportNow(ctx);
                } catch (Throwable t) {
                    toast("导出失败：" + t);
                    return;
                }
                toast(msg);
                com.secret.dyhide.uikit.Dialogs.alert(ctx, "导出日志", msg);
            }
        }), p);
        Cell.addRow(g, Cell.row(ctx, p, "适配日志位置",
                DyPaths.displayDir(), null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dialogs.alert(ctx, "适配日志",
                        "hooklog.txt：本次启动的 hook 结果\n"
                        + "adapt_log.txt：跨版本累积的适配历史\n"
                        + "dexmap.txt：dex 扫描得到的类名映射\n\n"
                        + "路径：" + DyPaths.displayDir()
                        + "\n落点：" + DyPaths.locationNote());
            }
        }), p);
        Cell.addRow(g, Cell.row(ctx, p, "状态", MainHook.isTempPaused() ? "临时显示中" : "隐藏生效中",
                null, false, null), p);
        return g;
    }

    private void pickEntries() {
        List<String> keys = MainHook.getDiscoveredProfileEntryKeys();
        if (keys == null || keys.isEmpty()) {
            Dialogs.alert(ctx, "还没扫描到入口", "先打开一次抖音「我」页，让模块扫到卡片入口后再回来勾选。");
            return;
        }
        pickMulti("选择要隐藏的入口", keys, MainHook.getProfileEntryNameList(),
                new PickSink() {
            @Override public void save(List<String> chosen) {
                MainHook.setProfileEntryEnabled(!chosen.isEmpty());
                MainHook.setProfileEntryNames(chosen);
                toast(chosen.isEmpty() ? "已关闭入口隐藏" : "已隐藏 " + chosen.size() + " 个入口");
            }
        }, new Labeler() {
            @Override public String label(String key) {
                return MainHook.getDiscoveredProfileEntryLabel(key);
            }
        });
    }

    private void pickTabs() {
        List<String> keys = MainHook.getDiscoveredProfileTabKeys();
        if (keys == null || keys.isEmpty()) {
            Dialogs.alert(ctx, "还没扫描到标签", "先打开一次抖音「我」页并左右滑动标签栏。");
            return;
        }
        pickMulti("选择要隐藏的标签", keys, MainHook.getProfileTabNameList(),
                new PickSink() {
            @Override public void save(List<String> chosen) {
                MainHook.setProfileTabEnabled(!chosen.isEmpty());
                MainHook.setProfileTabNames(chosen);
                toast(chosen.isEmpty() ? "已关闭标签隐藏" : "已隐藏 " + chosen.size() + " 个标签");
            }
        }, new Labeler() {
            @Override public String label(String key) {
                return MainHook.getDiscoveredProfileTabLabel(key);
            }
        });
    }

    interface PickSink {
        void save(List<String> chosen);
    }

    interface Labeler {
        String label(String key);
    }

    /** 通用多选抽屉：圆圈勾选，点顶栏「完成」提交 */
    private void pickMulti(String title, List<String> keys, List<String> cur,
                           final PickSink sink, final Labeler labeler) {
        final Sheet s = new Sheet(ctx);
        Palette pp = s.palette();
        s.title(title, "已选 0 项");
        final List<String> chosen = new ArrayList<>();
        if (cur != null) chosen.addAll(cur);
        s.setSubtitle("已选 " + chosen.size() + " 项");

        LinearLayout box = s.body();
        LinearLayout card = Cell.group(ctx, pp);
        box.addView(card);
        for (final String key : keys) {
            final TextView check = new TextView(ctx);
            final Runnable paint = new Runnable() {
                @Override public void run() {
                    paintCheck(check, pp, chosen.contains(key));
                }
            };
            paint.run();
            LinearLayout row = Cell.row(ctx, pp, labeler.label(key), null, check, false,
                    new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (chosen.contains(key)) chosen.remove(key);
                    else chosen.add(key);
                    paint.run();
                    s.setSubtitle("已选 " + chosen.size() + " 项");
                }
            });
            Cell.addRow(card, row, pp);
        }
        s.show();
        // 「完成」在 Sheet 内部，关闭前提交：用窗口 dismiss 监听兜底
        s.setOnDismiss(new Runnable() {
            @Override public void run() {
                sink.save(chosen);
            }
        });
    }

    private void paintCheck(TextView v, Palette pp, boolean sel) {
        int size = Ui.dp(ctx, 22);
        v.setText("");
        v.setWidth(size);
        v.setHeight(size);
        if (sel) {
            v.setBackground(Ui.round(ctx, pp.accent, 99f));
            v.setText("✓");
            v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
            v.setTextColor(0xFFFFFFFF);
            v.setGravity(Gravity.CENTER);
        } else {
            v.setBackground(circleStroke(pp));
        }
    }

    private android.graphics.drawable.Drawable circleStroke(Palette pp) {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setStroke(Ui.dp(ctx, 1.5f), pp.dark ? 0xFF48484A : 0xFFC7C7CC);
        g.setColor(0x00000000);
        return g;
    }

    private static String tail(String text, int maxLines) {
        if (text == null) return "";
        String[] lines = text.split("\n");
        int from = Math.max(0, lines.length - maxLines);
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < lines.length; i++) sb.append(lines[i]).append('\n');
        return sb.toString();
    }

    private String[] meta(String key) {
        for (String[] it : ITEMS) {
            if (it[0].equals(key)) return new String[]{it[1], it[2]};
        }
        return null;
    }
}
