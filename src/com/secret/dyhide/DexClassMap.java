package com.secret.dyhide;

import com.secret.dyhide.bridge.*;


import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 阶段二：dex 扫描结果 → hook 类名的动态映射 + 全程适配日志。
 *
 * 解决的问题：
 *   1) MainHook 的 hook 安装发生在 handleLoadPackage（最早），而 dex 扫描在
 *      MainActivity.onResume（晚）→ 扫描结果必须落盘，下次启动才能用。
 *   2) 任何一次适配（成功/失败/回退/MISS）都必须有日志，供更新抖音后诊断。
 *
 * 三个文件（都在抖音私有目录 dyhide/ 下，属主为 app 用户）：
 *   - dexmap.txt   : 语义名 → 当前真实类名（扫描后覆盖写，启动时读取）
 *   - hooklog.txt  : 本进程每一轮 hook 安装结果（启动时覆盖写）
 *   - adapt_log.txt: 适配历史（追加写，跨版本累积，含扫描 diff）
 *
 * 设计约束（沿用项目惯例）：
 *   - 纯 Java 8，不依赖 java.nio / android.*，避免 D8 匿名内部类问题
 *   - 所有文件操作 try/catch 包住，任何失败都不影响宿主
 */
public final class DexClassMap {

    private static final String TAG = "XProHideContacts";
    // 路径统一由 DyPaths 解析：优先 Android/data/<宿主>/files/com.secret.dyhide/
    private static String MAP_FILE() { return DyPaths.file("dexmap.txt"); }
    private static String HOOK_FILE() { return DyPaths.file("hooklog.txt"); }
    private static String HIST_FILE() { return DyPaths.file("adapt_log.txt"); }

    /** 需要动态化的语义名（与 DexFeatureScanner 的 feature.key 一致）。 */
    public static final String[] KEYS = {
            "profile_tab_manager",
            "im_search_source",
            "load_state",
            "user_comparable",
            "search_result_model"
    };
    /** 对应的中文说明，供日志与弹窗展示。 */
    public static final String[] LABELS = {
            "个人页标签管理",
            "IM 搜索源",
            "加载状态模型",
            "用户排序比较器",
            "搜索结果模型"
    };

    private static final Map<String, String> MAP = new LinkedHashMap<String, String>();
    private static final java.util.List<String> HOOK_LINES = new java.util.ArrayList<String>();
    private static volatile String mapMeta = "";
    private static volatile boolean loaded = false;
    /** 当前宿主版本，由 MainHook 在 handleLoadPackage 里第一时间塞进来（"41.3.0(410300)"）。 */
    private static volatile String hostVer = "";
    /** 本进程里每个 key 最后一次实际采用的来源（DEXMAP / HARDCODE），供日志如实标注。 */
    private static final Map<String, String> SRC = new java.util.HashMap<String, String>();
    /** 上次尝试读 dexmap 时 DyPaths 的目录戳；目录变了就重新计数重试 */
    private static volatile long lastTried = -1L;
    /** 同一目录下已经试过几次（provider 可能比 Context 晚一步就绪） */
    private static volatile int tries;

    private DexClassMap() {}

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
    }

    // ------------------------------------------------------------------
    // 映射读取 / 查询（MainHook 启动时调用）
    // ------------------------------------------------------------------

    /** 启动时读取 dexmap.txt；失败则映射为空，MainHook 全部走硬编码兜底。 */
    public static void load() {
        synchronized (MAP) {
            if (loaded) return;
            // 有 Context 之前 DyPaths 只能落到宿主私有目录，那里可能躺着上个版本
            // 遗留的 dexmap（41.3 的 X.0Zmq 之类）。读到它会把 loaded 置真、之后
            // 再也不读正本，整批钩子全被旧映射带偏 —— 宁可不读，等 Context 就绪。
            if (MainHook.appContext() == null) return;
            long stamp = DyPaths.stamp();
            if (stamp != lastTried) {
                lastTried = stamp;
                tries = 0;
            }
            // 同一目录最多试 5 次：外部存储 / provider 可能比 Application.attach 晚一步就绪
            if (tries >= 5) return;
            tries++;
            try {
                // 必须走 LogStore —— provider 模式下这个路径在模块私有目录，
                // 宿主 UID 用 File 直读会被 EACCES 拒绝。这是 dexmap 从 v21 起
                // 一直「有文件但不生效」的根因。
                String text = LogStore.readIfExists("dexmap.txt");
                if (text == null) {
                    Xp.log(TAG + ": dexmap not found at " + DyPaths.displayDir()
                            + " (try " + tries + "), will retry");
                    return;
                }
                MAP.clear();
                int n = 0;
                for (String line : text.split("\n")) {
                    String t = line.trim();
                    if (t.isEmpty()) continue;
                    if (t.startsWith("#")) {
                        if (t.startsWith("# host=")) mapMeta = t.substring(7).trim();
                        continue;
                    }
                    int eq = t.indexOf('=');
                    if (eq <= 0) continue;
                    String k = t.substring(0, eq).trim();
                    String v = t.substring(eq + 1).trim();
                    if (k.length() > 0 && v.length() > 0) {
                        MAP.put(k, v);
                        n++;
                    }
                }
                if (n == 0) {
                    Xp.log(TAG + ": dexmap empty at " + DyPaths.displayDir()
                            + " (try " + tries + "), will retry");
                    return;
                }
                // 版本戳校验：dexmap 只对写它那一版抖音有效。41.0.0 的表套到
                // 41.3 上就是「类名存在但含义不同」的静默错误 —— 宁可不读。
                String hv = hostVer;
                if (hv != null && hv.length() > 0 && mapMeta.length() > 0
                        && !sameVersion(mapMeta, hv)) {
                    MAP.clear();
                    Xp.log(TAG + ": dexmap 版本不匹配 (map=" + mapMeta
                            + " host=" + hv + ")，弃用，等重新解析");
                    return;
                }
                loaded = true;
                Xp.log(TAG + ": dexmap loaded " + n + " class mapping(s) ["
                        + mapMeta + "]");
            } catch (Throwable t) {
                Xp.log(TAG + ": dexmap load failed " + t.getClass().getSimpleName());
            }
        }
    }

    /** "41.0.0(410001)" / "?(410001)" 视为同一版：版本号相同且版本名未知时按版本号认。 */
    private static boolean sameVersion(String a, String b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        String ca = codeOf(a), cb = codeOf(b);
        if (ca.length() == 0 || !ca.equals(cb)) return false;
        String na = nameOf(a), nb = nameOf(b);
        if ("?".equals(na) || "?".equals(nb)) return true;
        return na.equals(nb);
    }

    private static String codeOf(String v) {
        int l = v.lastIndexOf('('), r = v.lastIndexOf(')');
        return (l >= 0 && r > l) ? v.substring(l + 1, r).trim() : "";
    }

    private static String nameOf(String v) {
        int l = v.lastIndexOf('(');
        return l > 0 ? v.substring(0, l).trim() : v.trim();
    }

    /** 宿主版本（"41.3.0(410300)"），MainHook 在 handleLoadPackage 最前面塞进来。 */
    public static void setHostVer(String v) {
        if (v != null && v.length() > 2 && !v.startsWith("?") && !v.startsWith("(-1")) {
            boolean changed = !v.equals(hostVer);
            hostVer = v;
            // 之前因为版本名是 "?" 被判成不匹配 / 或上下文没就绪耗光重试次数，这里给一次机会
            if (changed) {
                synchronized (MAP) {
                    lastTried = -1;
                    tries = 0;
                    if (loaded && mapMeta.length() > 0 && !sameVersion(mapMeta, v)) {
                        MAP.clear();
                        loaded = false;
                        Xp.log(TAG + ": dexmap 与宿主 " + v + " 不符，作废等重新解析");
                    }
                }
            }
        }
    }

    /** dexmap 是否属于当前这版宿主（同一版本号才可信）。 */
    public static boolean stampOk() {
        String hv = hostVer;
        return loaded && hv != null && hv.length() > 0
                && mapMeta != null && mapMeta.length() > 0 && mapMeta.equals(hv);
    }

    /** 宿主版本是否就是内置硬编码表那一版（41.0.0）。 */
    private static boolean sameAsTableVersion() {
        String hv = hostVer;
        if (hv == null || hv.length() == 0) return true;
        try {
            return hv.startsWith(HookTable.VERSION);
        } catch (Throwable t) {
            return true;
        }
    }

    /** 查映射：命中返回真实类名，否则返回硬编码兜底。 */
    public static String resolve(String key, String fallback) {
        if (!loaded) load();   // load() 内部自带限次，重复调用不会空转
        String dyn = null;
        if (key != null) {
            synchronized (MAP) {
                dyn = MAP.get(key);
            }
        }
        boolean dynUsable = dyn != null && dyn.length() > 0;
        // 双轨策略：
        //   ① 宿主就是硬编码表那一版（41.0.0）→ 硬编码优先。它是实测基线，
        //      扫描是启发式的，猜错的条目绝不能顶掉跑通过的名字（v29 的教训）。
        //   ② 宿主是别的版本 → dexmap 优先。这时候硬编码本来就是错的，
        //      扫出来且版本戳一致的名字才是唯一可用信息。
        boolean trustDyn = dynUsable && stampOk() && !sameAsTableVersion();
        String chosen;
        String src;
        if (trustDyn && classExists(dyn)) {
            chosen = dyn;
            src = "DEXMAP";
        } else if (fallback != null && classExists(fallback)) {
            chosen = fallback;
            src = "HARDCODE";
        } else if (dynUsable) {
            chosen = dyn;
            src = "DEXMAP";
        } else {
            chosen = fallback;
            src = "HARDCODE";
        }
        if (key != null) {
            synchronized (SRC) {
                SRC.put(key, src);
            }
        }
        return chosen;
    }

    private static boolean classExists(String name) {
        if (name == null || name.length() == 0) return false;
        try {
            ClassLoader cl = MainHook.HOST_CL;
            if (cl == null) return true;   // 宿主 ClassLoader 还没就绪，不判定，保持旧行为
            Class.forName(name, false, cl);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 该 key 本次实际是否来自动态映射（用于日志标注来源）。 */
    public static boolean isDynamic(String key) {
        if (key == null) return false;
        synchronized (SRC) {
            return "DEXMAP".equals(SRC.get(key));
        }
    }

    /** 当前映射元信息（宿主版本），供弹窗展示。 */
    public static String mapMeta() { return mapMeta; }

    // ------------------------------------------------------------------
    // hook 安装结果记录（MainHook 调用）
    // ------------------------------------------------------------------

    /**
     * 记录一个 hook 点的安装结果。
     * @param key      语义名（动态点用 feature key；静态点传 "static:xxx"）
     * @param label    中文说明
     * @param fallback 硬编码类名（兜底值）
     * @param used     实际使用的类名
     * @param ok       是否安装成功
     * @param detail   方法签名等补充信息
     */
    public static void recordHook(String key, String label, String fallback,
                                  String used, boolean ok, String detail) {
        String src = isDynamic(key) ? "DEXMAP" : "HARDCODE";
        String line = "[" + (ok ? " OK " : "FAIL") + "] " + now()
                + " | " + (label == null ? key : label)
                + " | key=" + key
                + " fallback=" + fallback
                + " used=" + used
                + " src=" + src
                + (detail == null || detail.length() == 0 ? "" : " | " + detail);
        synchronized (HOOK_LINES) {
            // 同一 key 重试成功时替换掉上一轮的 FAIL，别让日志出现「2 FAIL + 2 OK」双重记录
            String tag = "| key=" + key + " ";
            for (int i = HOOK_LINES.size() - 1; i >= 0; i--) {
                if (HOOK_LINES.get(i).indexOf(tag) > 0) HOOK_LINES.remove(i);
            }
            HOOK_LINES.add(line);
        }
        Xp.log(TAG + ": [adapt] " + line);
    }

    /** handleLoadPackage 末尾调用：把本轮 hook 结果落盘并追加到历史。 */
    /** 上一次 flush 是否写在了临时目录（Context 未就绪），用于事后补写 */
    private static volatile boolean wroteEarly;
    private static volatile boolean refreshing;

    /** 目录变成可共享目录后由 LogStore 回调：把 hooklog 补写一次并清理旧文件 */
    static void onDirReady() {
        if (!wroteEarly || refreshing) return;
        refreshing = true;
        try {
            flushHooks(MainHook.HOST_VER);
            DyPaths.cleanupLegacy();
        } catch (Throwable ignored) {
        } finally {
            refreshing = false;
        }
    }

    public static void flushHooks(String hostVer) {
        StringBuilder sb = new StringBuilder();
        sb.append("# dyhide hook install log\n");
        sb.append("# host=").append(hostVer).append("\n");
        sb.append("# time=").append(now()).append("\n");
        sb.append("# dir=").append(DyPaths.displayDir()).append("\n");
        sb.append("# note=").append(DyPaths.locationNote()).append("\n");
        sb.append("# api=102 table=").append(HookTable.VERSION).append("\n");
        int ok = 0, fail = 0;
        synchronized (HOOK_LINES) {
            for (String line : HOOK_LINES) {
                sb.append(line).append('\n');
                if (line.startsWith("[ OK ]")) ok++;
                else fail++;
            }
        }
        writeFile(HOOK_FILE(), sb.toString());
        wroteEarly = DyPaths.isLegacyDir();

        // 历史日志追加一段本轮汇总
        StringBuilder h = new StringBuilder();
        h.append("\n=== ").append(now()).append(" | ").append(hostVer).append(" | HOOK ===\n");
        h.append("hook install: ").append(ok).append(" ok, ").append(fail).append(" fail\n");
        synchronized (HOOK_LINES) {
            for (String line : HOOK_LINES) h.append(line).append('\n');
        }
        appendFile(HIST_FILE(), h.toString());
        Xp.log(TAG + ": hook log flushed " + ok + "/" + (ok + fail));
        try { RtLog.flush(); } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // 扫描结果落盘（CompatCheck 调用）
    // ------------------------------------------------------------------

    /**
     * 扫描完成后：写 dexmap.txt，并把与旧映射的 diff 记入历史日志。
     * @param hits    扫描结果
     * @param hostVer 宿主版本字符串
     * @return diff 摘要（供弹窗展示）
     */
    public static String saveHits(List<DexFeatureScanner.Hit> hits, String hostVer) {
        StringBuilder diff = new StringBuilder();
        StringBuilder map = new StringBuilder();
        map.append("# dyhide dynamic class map (auto generated)\n");
        map.append("# host=").append(hostVer).append("\n");
        map.append("# time=").append(now()).append("\n");

        int ok = 0;
        if (hits != null) {
            for (DexFeatureScanner.Hit h : hits) {
                if (!h.ok || h.javaName == null || h.javaName.length() == 0) continue;
                map.append(h.key).append('=').append(h.javaName).append('\n');
                ok++;
                String old = MAP.get(h.key);
                if (old == null) {
                    diff.append("  + ").append(h.key).append(" = ").append(h.javaName).append(" (新增)\n");
                } else if (!old.equals(h.javaName)) {
                    diff.append("  ~ ").append(h.key).append(": ")
                            .append(old).append(" -> ").append(h.javaName).append(" (变化)\n");
                }
            }
        }
        writeFile(MAP_FILE(), map.toString());

        // 更新内存映射，让同进程后续读取一致
        synchronized (MAP) {
            MAP.clear();
            if (hits != null) {
                for (DexFeatureScanner.Hit h : hits) {
                    if (h.ok && h.javaName != null && h.javaName.length() > 0) {
                        MAP.put(h.key, h.javaName);
                    }
                }
            }
            mapMeta = hostVer;
        }

        StringBuilder hist = new StringBuilder();
        hist.append("\n=== ").append(now()).append(" | ").append(hostVer).append(" | SCAN ===\n");
        hist.append("dex feature scan: ").append(ok).append(" mapping(s) saved\n");
        if (hits != null) {
            for (DexFeatureScanner.Hit h : hits) {
                hist.append(h.ok ? "  [OK] " : "  [MISS] ").append(h.key).append(" -> ")
                        .append(h.ok ? h.javaName : "未找到").append('\n');
            }
        }
        hist.append(diff);
        appendFile(HIST_FILE(), hist.toString());
        Xp.log(TAG + ": dexmap saved " + ok + " mapping(s) [" + hostVer + "]");

        return diff.length() == 0 ? "类名无变化" : diff.toString();
    }

    /** 扫描失败也要留痕。 */
    public static void recordScanError(String hostVer, String error) {
        StringBuilder hist = new StringBuilder();
        hist.append("\n=== ").append(now()).append(" | ").append(hostVer).append(" | SCAN ===\n");
        hist.append("dex feature scan FAILED: ").append(error).append('\n');
        appendFile(HIST_FILE(), hist.toString());
        Xp.log(TAG + ": [adapt] scan failed " + error);
    }

    // ------------------------------------------------------------------
    // 日志读取 / 导出（CompatCheck 调用）
    // ------------------------------------------------------------------

    /** 读取本轮 hook 日志，供弹窗展示。 */
    public static String readHookLog() { return readFile(HOOK_FILE()); }

    /** 读取适配历史，供导出。 */
    public static String readHistory() { return readFile(HIST_FILE()); }

    public static String readMap() { return readFile(MAP_FILE()); }

    /** 导出用的完整适配段落。 */
    public static String formatForExport() {
        StringBuilder sb = new StringBuilder();
        sb.append("---- 动态类名映射 (dexmap) ----\n");
        sb.append(readFile(MAP_FILE())).append('\n');
        sb.append("---- 本轮 hook 安装日志 ----\n");
        sb.append(readHookLog()).append('\n');
        sb.append("---- 适配历史 ----\n");
        sb.append(readHistory()).append('\n');
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // 文件工具
    // ------------------------------------------------------------------

    private static void writeFile(String path, String content) {
        LogStore.write(baseName(path), content);
    }

    private static void appendFile(String path, String content) {
        LogStore.append(baseName(path), content);
    }

    private static String readFile(String path) {
        return LogStore.read(baseName(path));
    }

    private static String baseName(String path) {
        if (path == null) return "log.txt";
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }
}
