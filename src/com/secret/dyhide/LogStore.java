package com.secret.dyhide;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;

/**
 * 日志/映射文本的统一读写入口，两种后端：
 *
 *  - FILE：目录可写时直接落盘（模块外部目录 / 宿主外部目录 / 宿主私有目录）
 *  - PROVIDER：宿主进程无权写模块私有目录时，通过 LogProvider 借模块自己的 UID 落盘
 *              → /data/user/0/com.secret.dyhide/files/logs/<name>
 *
 * 任何异常都吞掉：日志写失败可以丢，绝不能影响 hook 主流程。
 */
public final class LogStore {

    private static final Uri URI = Uri.parse("content://" + LogProvider.AUTHORITY + "/log");

    private LogStore() {}

    private static volatile boolean reflushTried;

    public static void write(String name, String text) {
        if (DyPaths.mode() == DyPaths.MODE_PROVIDER) {
            insert(name, text, false);
        } else {
            fileWrite(name, text, false);
        }
        maybeReflush();
    }

    /** 第一次写进“可共享目录”时，把之前写在临时目录里的 hooklog 补写一份 */
    private static void maybeReflush() {
        if (reflushTried) return;
        try {
            if (DyPaths.isLegacyDir()) return;
            reflushTried = true;
            DexClassMap.onDirReady();
        } catch (Throwable ignored) {
        }
    }

    public static void append(String name, String text) {
        if (DyPaths.mode() == DyPaths.MODE_PROVIDER) {
            insert(name, text, true);
        } else {
            fileWrite(name, text, true);
        }
        maybeReflush();
    }

    public static String read(String name) {
        if (DyPaths.mode() == DyPaths.MODE_PROVIDER) {
            String s = providerRead(name);
            if (s != null) return s;
        }
        return fileRead(name);
    }

    /**
     * 读文本，文件不存在返回 null（区分「还没生成」与「空文件」）。
     * 关键：provider 模式下必须走 ContentResolver —— 宿主 UID 打不开模块私有目录。
     */
    static String readIfExists(String name) {
        if (DyPaths.mode() == DyPaths.MODE_PROVIDER) {
            return providerRead(name);
        }
        try {
            File f = new File(DyPaths.logDir(), name);
            if (!f.isFile()) return null;
        } catch (Throwable t) {
            return null;
        }
        return fileRead(name);
    }

    public static boolean exists(String name) {
        if (DyPaths.mode() == DyPaths.MODE_PROVIDER) {
            return providerRead(name) != null;
        }
        try { return new File(DyPaths.logDir(), name).isFile(); } catch (Throwable t) { return false; }
    }

    // ---------------------------------------------------------------- file

    private static void fileWrite(String name, String text, boolean append) {
        FileOutputStream out = null;
        try {
            File dir = DyPaths.logDir();
            if (!dir.isDirectory()) dir.mkdirs();
            out = new FileOutputStream(new File(dir, name), append);
            out.write(text.getBytes("UTF-8"));
            out.flush();
        } catch (Throwable ignored) {
        } finally {
            try { if (out != null) out.close(); } catch (Throwable ignored) {}
        }
    }

    private static String fileRead(String name) {
        BufferedReader r = null;
        StringBuilder sb = new StringBuilder();
        try {
            File f = new File(DyPaths.logDir(), name);
            if (!f.isFile()) return "(无记录)";
            r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        } catch (Throwable t) {
            return "(读取失败: " + t.getClass().getSimpleName() + ")";
        } finally {
            try { if (r != null) r.close(); } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ provider

    private static void insert(String name, String text, boolean append) {
        try {
            Context c = MainHook.appContext();
            if (c == null) return;
            ContentValues v = new ContentValues();
            v.put(LogProvider.COL_NAME, name);
            v.put(LogProvider.COL_TEXT, text);
            v.put(LogProvider.COL_MODE, append ? "append" : "write");
            c.getContentResolver().insert(URI, v);
        } catch (Throwable ignored) {
        }
    }

    /** null = provider 不可用或没有该文件 */
    private static String providerRead(String name) {
        Cursor cur = null;
        try {
            Context c = MainHook.appContext();
            if (c == null) return null;
            ContentResolver cr = c.getContentResolver();
            cur = cr.query(URI, null, name, null, null);
            if (cur == null || !cur.moveToFirst()) return null;
            String text = cur.getString(1);
            return text == null ? null : text;
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (cur != null) cur.close(); } catch (Throwable ignored) {}
        }
    }

    /** 探测 provider 是否活着（模块未安装/被禁用时返回 false） */
    static boolean providerAlive() {
        try {
            Context c = MainHook.appContext();
            if (c == null) return false;
            Cursor cur = c.getContentResolver().query(URI, null, "ping.txt", null, null);
            boolean ok = cur != null;
            try { if (cur != null) cur.close(); } catch (Throwable ignored) {}
            return ok;
        } catch (Throwable t) {
            return false;
        }
    }
}
