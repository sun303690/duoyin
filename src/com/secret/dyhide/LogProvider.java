package com.secret.dyhide;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;

/**
 * 日志代理（运行在本模块自己的进程里，UID = com.secret.dyhide）。
 *
 * 宿主进程（抖音 UID）写不进 /data/user/0/com.secret.dyhide/，所以由这里的 provider
 * 代替它落盘：hook 侧通过 ContentResolver insert/query 读写，实际文件在
 *   /data/user/0/com.secret.dyhide/files/logs/<name>
 */
public class LogProvider extends ContentProvider {

    public static final String AUTHORITY = "com.secret.dyhide.logs";
    public static final String COL_NAME = "name";
    public static final String COL_TEXT = "text";
    public static final String COL_MODE = "mode";   // append | write

    @Override public boolean onCreate() { return true; }

    private File dir() {
        Context c = getContext();
        File d = c == null ? new File("/data/data/com.secret.dyhide/files/logs")
                : new File(c.getFilesDir(), "logs");
        try { if (!d.isDirectory()) d.mkdirs(); } catch (Throwable ignored) {}
        return d;
    }

    private static String safe(String name) {
        if (name == null) return "log.txt";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9') || ch == '.' || ch == '_' || ch == '-') {
                sb.append(ch);
            }
        }
        return sb.length() == 0 ? "log.txt" : sb.toString();
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        String name = selection != null ? selection
                : (selectionArgs != null && selectionArgs.length > 0 ? selectionArgs[0] : null);
        MatrixCursor cur = new MatrixCursor(new String[]{COL_NAME, COL_TEXT});
        if (name == null) return cur;
        String n = safe(name);
        // 返回空游标 = 文件不存在；有行但内容为 "" = 文件存在但空。
        // 两者必须区分：调用方靠 null 判断「还没生成」，否则会被空内容误判成已就绪。
        File f = new File(dir(), n);
        if (!f.isFile()) return cur;
        cur.addRow(new Object[]{n, read(n)});
        return cur;
    }

    @Override public Uri insert(Uri uri, ContentValues v) {
        if (v == null) return null;
        String name = safe(v.getAsString(COL_NAME));
        String text = v.getAsString(COL_TEXT);
        String mode = v.getAsString(COL_MODE);
        if (text == null) text = "";
        boolean append = !"write".equals(mode);
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(new File(dir(), name), append);
            out.write(text.getBytes("UTF-8"));
            out.flush();
        } catch (Throwable ignored) {
        } finally {
            try { if (out != null) out.close(); } catch (Throwable ignored) {}
        }
        return Uri.withAppendedPath(uri, name);
    }

    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        String name = selection != null ? selection
                : (selectionArgs != null && selectionArgs.length > 0 ? selectionArgs[0] : null);
        if (name == null) return 0;
        File f = new File(dir(), safe(name));
        return f.delete() ? 1 : 0;
    }

    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }

    @Override public String getType(Uri uri) { return "text/plain"; }

    private String read(String name) {
        BufferedReader r = null;
        StringBuilder sb = new StringBuilder();
        try {
            File f = new File(dir(), name);
            if (!f.isFile()) return "";
            r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        } catch (Throwable ignored) {
        } finally {
            try { if (r != null) r.close(); } catch (Throwable ignored) {}
        }
        return sb.toString();
    }
}
