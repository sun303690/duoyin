package com.secret.dyhide;

import java.io.FileInputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * 运行时日志。Xp.log 只进 logcat，用户拿不到；这里再攒一份进 runtime.txt
 * （走 LogStore → 外部目录或 provider，面板「复制日志」能直接导出）。
 *
 * 只在内存里攒，攒够 FLUSH_EVERY 行才落一次盘，避免 hook 热点里频繁 IO。
 *
 * 53.0 起两个关键修正：
 *  1) 多进程分文件。抖音会拉起 :sandboxed_process0 / :push 等进程，它们同样加载本模块，
 *     以前大家都写 runtime.txt 且是「覆盖写」，谁最后 flush 谁赢 —— 主进程里真正的
 *     自动评论行为会被沙箱进程启动日志整段盖掉。现在主进程仍写 runtime.txt（保持兼容），
 *     其他进程写 runtime.<进程后缀>.txt，互不干扰。
 *  2) 覆盖写改增量追加（只追加新行），文件超过 MAX_BYTES 才裁剪尾部 —— 重启不再丢历史。
 */
public final class RtLog {

    /** 主进程不加后缀，其他进程 runtime.<tag>.txt */
    private static final String BASE = "runtime";

    private static final int MAX_LINES = 600;
    private static final int FLUSH_EVERY = 30;
    /** 文件超过这个大小就裁到尾部 KEEP_LINES 行 */
    private static final long MAX_BYTES = 256 * 1024L;
    private static final int KEEP_LINES = 800;
    /** 每 N 次 flush 检查一次体积 */
    private static final int COMPACT_EVERY = 20;

    private static final ArrayList<String> BUF = new ArrayList<String>();
    /** 自上次落盘以来尚未写出的行 */
    private static final ArrayList<String> DELTA = new ArrayList<String>();
    private static final Object LOCK = new Object();
    private static volatile int sinceFlush = 0;
    private static volatile int flushCount = 0;
    /** flush 期间禁止再记，避免 LogStore 内部再触发 log 造成递归。 */
    private static volatile boolean flushing = false;

    private static volatile String fileCache;

    private RtLog() {}

    /** 进程后缀：主进程返回 ""，其他进程返回 ".sandboxed_process0" 之类 */
    private static String procSuffix() {
        String s = fileCache;
        if (s != null) return s;
        String tag = "";
        FileInputStream in = null;
        try {
            byte[] b = new byte[256];
            in = new FileInputStream("/proc/self/cmdline");
            int n = in.read(b);
            if (n > 0) {
                String cmd = new String(b, 0, n, "UTF-8");
                int z = cmd.indexOf('\0');
                if (z > 0) cmd = cmd.substring(0, z);
                int i = cmd.indexOf(':');
                if (i > 0 && i + 1 < cmd.length()) {
                    String t = cmd.substring(i + 1).replaceAll("[^A-Za-z0-9_.-]", "_");
                    if (t.length() > 24) t = t.substring(0, 24);
                    tag = "." + t;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
        }
        s = BASE + tag + ".txt";
        fileCache = s;
        return s;
    }

    /** 当前进程的日志文件名（面板/导出用） */
    public static String fileName() {
        return procSuffix();
    }

    public static void add(String tag, String msg) {
        if (msg == null || flushing) return;
        // 落盘线程自己产生的日志不再回流，否则会自激
        try {
            if (Thread.currentThread().getName().startsWith("dyhide-rtlog")) return;
        } catch (Throwable ignored) {
        }
        boolean needFlush;
        synchronized (LOCK) {
            String ts = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
                    .format(new Date());
            String line = ts + " [" + tag + "] " + msg;
            BUF.add(line);
            DELTA.add(line);
            while (BUF.size() > MAX_LINES) BUF.remove(0);
            needFlush = ++sinceFlush >= FLUSH_EVERY;
            if (needFlush) sinceFlush = 0;
        }
        if (needFlush) flush();
    }

    /** 立即落盘（异步：绝不在主线程 / hook 线程里做 IO）。 */
    public static void flush() {
        if (flushing) return;
        flushing = true;
        try {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        String text;
                        boolean first;
                        synchronized (LOCK) {
                            if (DELTA.isEmpty()) {
                                flushing = false;
                                return;
                            }
                            StringBuilder sb = new StringBuilder();
                            for (String s : DELTA) sb.append(s).append('\n');
                            DELTA.clear();
                            text = sb.toString();
                            first = !LogStore.exists(procSuffix());
                            flushCount++;
                        }
                        // 首次落盘补个文件头，之后只追加新行
                        if (first) {
                            text = "# dyhide runtime log proc=" + procSuffix()
                                    + " lines<=" + MAX_LINES + "\n" + text;
                        }
                        LogStore.append(procSuffix(), text);
                        if (flushCount % COMPACT_EVERY == 0) compact();
                    } catch (Throwable ignored) {
                    } finally {
                        flushing = false;
                    }
                }
            }, "dyhide-rtlog");
            t.setDaemon(true);
            t.start();
        } catch (Throwable t) {
            flushing = false;
        }
    }

    /** 文件过大时裁到尾部 KEEP_LINES 行（覆盖写，只留最近记录） */
    private static void compact() {
        try {
            String all = LogStore.read(procSuffix());
            if (all == null || all.length() < MAX_BYTES) return;
            String[] lines = all.split("\n");
            int from = Math.max(0, lines.length - KEEP_LINES);
            StringBuilder sb = new StringBuilder();
            sb.append("# dyhide runtime log proc=").append(procSuffix())
                    .append(" (compacted)\n");
            for (int i = from; i < lines.length; i++) {
                if (lines[i].length() > 0) sb.append(lines[i]).append('\n');
            }
            LogStore.write(procSuffix(), sb.toString());
        } catch (Throwable ignored) {
        }
    }

    /** 清空（面板「清日志」用）。 */
    public static void clear() {
        synchronized (LOCK) {
            BUF.clear();
            DELTA.clear();
            sinceFlush = 0;
        }
        try {
            LogStore.write(procSuffix(), "# dyhide runtime log proc=" + procSuffix()
                    + " lines=0\n");
        } catch (Throwable ignored) {}
    }
}
