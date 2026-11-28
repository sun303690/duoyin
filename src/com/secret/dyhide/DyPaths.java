package com.secret.dyhide;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;

/**
 * 统一路径解析。按优先级尝试，第一处「真的能写」的目录胜出：
 *
 *  1) 模块自己的外部目录（宿主进程用 createPackageContext 借道）
 *     /storage/emulated/0/Android/data/com.secret.dyhide/files/
 *  2) 宿主的外部目录（一定可写，因为就是抖音自己的沙箱）
 *     /storage/emulated/0/Android/data/com.ss.android.ugc.aweme/files/com.secret.dyhide/
 *  3) 宿主私有目录（兜底，任何情况下都能写）
 *     /data/user/0/com.ss.android.ugc.aweme/dyhide/
 *
 * 注意：Android 10+ 的 FUSE 对 Android/data/<别的包>/ 有 UID 级限制，宿主进程（抖音 UID）
 * 写模块包目录通常会被 EACCES 拒绝——所以这里不能“假定能写”，必须先落盘探针验证，
 * 失败就自动降级，绝不因为路径写不进去影响 hook 主流程。
 */
public final class DyPaths {

    /** 模块包名，用作目录名与 createPackageContext 的目标 */
    public static final String MODULE_PKG = "com.secret.dyhide";

    private static final String LEGACY_DIR =
            "/data/user/0/com.ss.android.ugc.aweme/dyhide";

    public static final int MODE_FILE = 0;
    public static final int MODE_PROVIDER = 1;   // 走 LogProvider，落到模块私有目录

    private static volatile File cached;
    private static volatile int mode = MODE_FILE;
    private static volatile String note = "";

    private DyPaths() {}

    public static File logDir() {
        File d = cached;
        if (d != null && (d.isDirectory() || mode == MODE_PROVIDER)) return d;

        // handleLoadPackage 阶段 Application 还没 attach，拿不到 Context。
        // 此时先用私有目录顶一下，但不缓存，等有 Context 后再重新判定。
        if (MainHook.appContext() == null) {
            File tmp = new File(LEGACY_DIR);
            ensure(tmp);
            return tmp;
        }

        // 1) 模块包自己的外部目录（最直观，文件管理器能直接看）
        File own = moduleExternalDir();
        if (own != null && probe(own)) {
            cached = own;
            mode = MODE_FILE;
            note = "模块外部目录";
            migrate(own);
            return own;
        }

        // 2) 模块私有目录：宿主 UID 写不进去，借 LogProvider 代写
        if (LogStore.providerAlive()) {
            File virtual = new File("/data/user/0/" + MODULE_PKG + "/files/logs");
            cached = virtual;
            mode = MODE_PROVIDER;
            note = "模块私有目录（经 LogProvider）";
            migrateViaProvider();
            return virtual;
        }

        // 3) 宿主的外部目录（一定是抖音自己的沙箱，可写）
        File host = hostExternalDir();
        if (host != null && probe(host)) {
            cached = host;
            mode = MODE_FILE;
            note = "宿主外部目录";
            migrate(host);
            return host;
        }

        // 4) 宿主私有目录兜底。
        // 注意：这一档【不能缓存】——Application.attach 早期外部存储常常还没挂载，
        // 一旦把 legacy 缓存下来，后面就再也不会重新探测，日志会永远留在私有目录。
        File legacy = new File(LEGACY_DIR);
        ensure(legacy);
        mode = MODE_FILE;
        note = "宿主私有目录（兜底）";
        return legacy;
    }

    /** 当前是否还是宿主私有目录（说明 Context 还没就绪） */
    public static boolean isLegacyDir() {
        File d = logDir();
        return d != null && LEGACY_DIR.equals(d.getAbsolutePath());
    }

    /** 真正落到可共享目录后，把旧目录里的同名文件清掉，避免两份日志打架 */
    public static void cleanupLegacy() {
        try {
            if (isLegacyDir()) return;
            String[] names = {"dexmap.txt", "hooklog.txt", "adapt_log.txt", "compat_stamp.txt", "runtime.txt"};
            for (String n : names) {
                File f = new File(LEGACY_DIR, n);
                if (f.isFile()) f.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    public static int mode() {
        if (cached == null) logDir();
        return mode;
    }

    public static String file(String name) {
        return new File(logDir(), name).getAbsolutePath();
    }

    /** 面板展示：路径 + 实际落在哪一档 */
    /** 当前目录的指纹（路径的 hash），用于判断"读文件时和现在是不是同一个地方" */
    public static long stamp() {
        String p = displayDir();
        return p == null ? 0L : p.hashCode();
    }

    public static String displayDir() {
        return logDir().getAbsolutePath() + "/";
    }

    public static String locationNote() {
        logDir();
        return note;
    }

    /** /storage/emulated/0/Android/data/com.secret.dyhide/files */
    private static File moduleExternalDir() {
        try {
            Context host = MainHook.appContext();
            if (host == null) return null;
            Context self = host.createPackageContext(MODULE_PKG, 0);
            return self.getExternalFilesDir(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** /storage/emulated/0/Android/data/com.ss.android.ugc.aweme/files/com.secret.dyhide */
    private static File hostExternalDir() {
        try {
            Context host = MainHook.appContext();
            File ext = host == null ? null : host.getExternalFilesDir(null);
            return ext == null ? null : new File(ext, MODULE_PKG);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 真正写一次再删掉，确认这个目录当前 UID 可写 */
    private static boolean probe(File dir) {
        if (!ensure(dir)) return false;
        File p = new File(dir, ".writetest");
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(p);
            out.write('k');
            out.flush();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            try { if (out != null) out.close(); } catch (Throwable ignored) {}
            try { p.delete(); } catch (Throwable ignored) {}
        }
    }

    private static boolean ensure(File dir) {
        try {
            if (!dir.isDirectory()) dir.mkdirs();
            return dir.isDirectory();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 老日志搬一次（只搬不删，原文件留着当备份） */
    private static void migrate(File dst) {
        try {
            if (dst == null || LEGACY_DIR.equals(dst.getAbsolutePath())) return;
            String[] names = {"dexmap.txt", "hooklog.txt", "adapt_log.txt", "compat_stamp.txt", "runtime.txt"};
            for (String n : names) {
                File from = new File(LEGACY_DIR, n);
                File to = new File(dst, n);
                if (from.isFile() && from.length() > 0 && !to.exists()) copy(from, to);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Provider 模式下没法直接拷文件，只能读老内容再经 provider 写一遍 */
    private static void migrateViaProvider() {
        try {
            String[] names = {"dexmap.txt", "hooklog.txt", "adapt_log.txt", "compat_stamp.txt", "runtime.txt"};
            for (String n : names) {
                File from = new File(LEGACY_DIR, n);
                if (!from.isFile() || from.length() == 0) continue;
                if (LogStore.exists(n)) continue;
                String text = readLegacy(from);
                if (text != null && text.length() > 0) LogStore.write(n, text);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String readLegacy(File f) {
        BufferedReader r = null;
        StringBuilder sb = new StringBuilder();
        try {
            r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (r != null) r.close(); } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    private static void copy(File from, File to) {
        FileInputStream in = null;
        FileOutputStream out = null;
        try {
            in = new FileInputStream(from);
            out = new FileOutputStream(to);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Throwable ignored) {
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
            try { if (out != null) out.close(); } catch (Throwable ignored) {}
        }
    }
}
