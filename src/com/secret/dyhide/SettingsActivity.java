package com.secret.dyhide;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

import com.secret.dyhide.uikit.Cell;
import com.secret.dyhide.uikit.Palette;
import com.secret.dyhide.uikit.Ui;

/** 模块独立入口页（v14，iOS 风格）：只做说明与快捷操作，配置在抖音内 #dy 完成。 */
public class SettingsActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final Palette p = Palette.of(this);

        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 21) {
            w.setStatusBarColor(p.bg);
            w.setNavigationBarColor(p.bg);
        }
        if (Build.VERSION.SDK_INT >= 23) {
            View dv = w.getDecorView();
            int flags = dv.getSystemUiVisibility();
            if (!p.dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            dv.setSystemUiVisibility(flags);
        }

        LinearLayout root = Ui.v(this);
        root.setBackgroundColor(p.bg);
        int top = Ui.dp(this, 24);
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) top = getResources().getDimensionPixelSize(id);
        } catch (Throwable ignored) {
        }
        root.setPadding(Ui.dp(this, 16), top + Ui.dp(this, 4), Ui.dp(this, 16), 0);

        LinearLayout head = Ui.v(this);
        head.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 14));
        TextView t = Cell.bigTitle(this, p, "dyhide");
        head.addView(t);
        TextView sub = Ui.subtitle(this, "v14 · 按名单隐藏抖音联系人", p);
        Ui.margins(sub, 0, Ui.dp(this, 3), 0, 0);
        head.addView(sub);
        root.addView(head);

        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout body = Ui.v(this);
        sc.addView(body);
        root.addView(sc, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 状态卡
        LinearLayout hero = Cell.group(this, p);
        LinearLayout heroRow = Ui.h(this);
        Ui.pad(this, heroRow, 14, 13, 14, 13);
        View dot = new View(this);
        dot.setBackground(Ui.round(this, p.green, 99f));
        heroRow.addView(dot, Ui.lp(Ui.dp(this, 9), Ui.dp(this, 9)));
        LinearLayout heroCol = Ui.v(this);
        Ui.margins(heroCol, Ui.dp(this, 10), 0, 0, 0);
        heroRow.addView(heroCol);
        heroCol.addView(Ui.text(this, "模块已安装", 15.5f, p.t1, true));
        heroCol.addView(Ui.subtitle(this, "在 LSPosed 里启用并勾选抖音后重启抖音", p));
        hero.addView(heroRow);
        body.addView(hero);

        body.addView(Cell.section(this, p, "使用步骤"));
        LinearLayout steps = Cell.group(this, p);
        Cell.addRow(steps, Cell.row(this, p, "1 · 启用模块",
                "LSPosed → 模块 → dyhide → 勾选「抖音」", null, false, null), p);
        Cell.addRow(steps, Cell.row(this, p, "2 · 重启抖音",
                "从最近任务里划掉抖音再打开", null, false, null), p);
        Cell.addRow(steps, Cell.row(this, p, "3 · 打开面板",
                "任意输入框输入 #dy", Cell.chip(this, p, "#dy"), false, null), p);
        body.addView(steps);

        body.addView(Cell.section(this, p, "快捷操作"));
        LinearLayout acts = Cell.group(this, p);
        Cell.addRow(acts, Cell.row(this, p, "打开抖音", null, null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent i = getPackageManager()
                            .getLaunchIntentForPackage("com.ss.android.ugc.aweme");
                    if (i == null) {
                        toast("没找到抖音");
                        return;
                    }
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Throwable e) {
                    toast("启动失败：" + e);
                }
            }
        }), p);
        Cell.addRow(acts, Cell.row(this, p, "复制触发词", "#dy", null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    ClipboardManager cm = (ClipboardManager)
                            getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("dyhide", "#dy"));
                    toast("已复制 #dy，去抖音任意输入框粘贴");
                } catch (Throwable e) {
                    toast("复制失败");
                }
            }
        }), p);
        Cell.addRow(acts, Cell.row(this, p, "在抖音里打开隐藏面板",
                "抖音在前台时点这里，不用打 #dy", null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent i = new Intent("com.secret.dyhide.OPEN_PANEL");
                    i.setPackage("com.ss.android.ugc.aweme");
                    i.addFlags(0x01000000 /* FLAG_RECEIVER_INCLUDE_BACKGROUND */);
                    sendBroadcast(i);
                    toast("已发送，切到抖音看看");
                } catch (Throwable e) {
                    toast("发送失败：" + e);
                }
            }
        }), p);
        body.addView(acts);

        body.addView(Cell.section(this, p, "日志"));
        LinearLayout logs = Cell.group(this, p);
        Cell.addRow(logs, Cell.row(this, p, "查看日志",
                "hooklog / adapt_log / dexmap（本机直接读）", null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                com.secret.dyhide.uikit.Dialogs.longText(SettingsActivity.this,
                        "模块日志", readAllLogs());
            }
        }), p);
        Cell.addRow(logs, Cell.row(this, p, "导出到 Download",
                "打包成 txt，文件管理器里直接看", null, true,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                toast(exportLogs());
            }
        }), p);
        body.addView(logs);

        TextView tip = Ui.subtitle(this,
                "配置与名单都保存在抖音私有目录，卸载抖音会一并清除。"
                + "本模块只做界面级隐藏，数据仍在服务端，不要用于规避取证。", p);
        Ui.pad(this, tip, 6, 18, 6, 28);
        body.addView(tip);

        setContentView(root);
    }

    /** 模块自己的进程，可直接读私有目录里的 logs/ 与外部 files/ */
    private String readAllLogs() {
        StringBuilder sb = new StringBuilder();
        String[] names = {"hooklog.txt", "adapt_log.txt", "dexmap.txt", "compat_stamp.txt", "runtime.txt"};
        java.util.List<File> dirs = new java.util.ArrayList<File>();
        dirs.add(new File(getFilesDir(), "logs"));
        File ext = getExternalFilesDir(null);
        if (ext != null) dirs.add(ext);
        // hook 跑在抖音进程里，日志实际写在抖音的外部目录（本 App 通常读不到，
        // 但部分 ROM 的 FUSE 策略较松，能读到就直接给用户看）
        dirs.add(new File("/storage/emulated/0/Android/data/com.ss.android.ugc.aweme/files/com.secret.dyhide"));
        dirs.add(new File("/data/user/0/com.ss.android.ugc.aweme/dyhide"));
        sb.append("查找目录：\n");
        for (File d : dirs) sb.append("  ").append(d.getAbsolutePath()).append("\n");
        sb.append("\n");
        boolean any = false;
        for (File d : dirs) {
            for (String n : names) {
                File f = new File(d, n);
                if (!f.isFile()) continue;
                any = true;
                sb.append("===== ").append(f.getAbsolutePath())
                        .append(" (").append(f.length()).append(" bytes) =====\n");
                sb.append(readFile(f)).append("\n");
            }
        }
        if (!any) {
            sb.append("本 App 读不到日志文件。\n\n"
                    + "hook 运行在抖音进程里，日志写在抖音自己的外部目录：\n"
                    + "  Android/data/com.ss.android.ugc.aweme/files/com.secret.dyhide/\n\n"
                    + "跨 App 读取另一个包的 Android/data 会被系统 FUSE 拦掉（Android 11+），"
                    + "所以这里读不到属于正常现象。正确姿势：\n\n"
                    + "1) 打开抖音，任意输入框输入 #dy\n"
                    + "2) 面板 → 诊断 → 「查看日志」（直接看）或「导出日志到 Download」\n"
                    + "3) 导出的 txt 在系统下载目录，任何 App 都能看\n\n"
                    + "如果抖音里也看不到，说明钩子没跑：检查 LSPosed 是否勾选抖音、是否重启过抖音。");
        }
        return sb.toString();
    }

    private String readFile(File f) {
        java.io.BufferedReader r = null;
        StringBuilder sb = new StringBuilder();
        try {
            r = new java.io.BufferedReader(new java.io.InputStreamReader(
                    new java.io.FileInputStream(f), "UTF-8"));
            String line;
            int n = 0;
            while ((line = r.readLine()) != null && n++ < 800) sb.append(line).append('\n');
        } catch (Throwable t) {
            return "(读取失败: " + t + ")";
        } finally {
            try { if (r != null) r.close(); } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    private String exportLogs() {
        String name = "dyhide-log-" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss",
                java.util.Locale.getDefault()).format(new java.util.Date()) + ".txt";
        byte[] data;
        try {
            data = readAllLogs().getBytes("UTF-8");
        } catch (Throwable t) {
            return "导出失败: " + t;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain");
                v.put(android.provider.MediaStore.Downloads.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_DOWNLOADS + "/dyhide");
                android.net.Uri uri = getContentResolver().insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri != null) {
                    java.io.OutputStream os = getContentResolver().openOutputStream(uri);
                    if (os != null) {
                        os.write(data);
                        os.flush();
                        os.close();
                        return "已导出到 Download/dyhide/" + name;
                    }
                }
            } catch (Throwable t) {
                return "导出失败: " + t;
            }
        }
        try {
            File ext = getExternalFilesDir(null);
            File dir = ext == null ? getFilesDir() : ext;
            File f = new File(dir, name);
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            out.write(data);
            out.close();
            return "已导出到 " + f.getAbsolutePath();
        } catch (Throwable t) {
            return "导出失败: " + t;
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
