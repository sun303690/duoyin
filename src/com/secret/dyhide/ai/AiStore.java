package com.secret.dyhide.ai;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/**
 * 模型与自动回复配置的落盘。文件放在宿主目录 dyhide/ai.json：
 *   /data/user/0/com.ss.android.ugc.aweme/dyhide/ai.json
 * 面板（宿主进程）读写，hook 侧只读。写入走 tmp + rename，读侧按 mtime 失效缓存。
 */
public final class AiStore {

    private static final String FILE = "ai.json";
    private static final String KEY_MODELS = "models";
    private static final String KEY_AUTO = "auto";

    private static volatile AiModels cachedModels;
    private static volatile JSONObject cachedFlags;
    private static volatile AutoReplySettings cachedAuto;
    private static volatile long cachedStamp = -1L;
    private static final Object LOCK = new Object();

    private AiStore() {
    }

    private static File file(Context ctx) {
        File dir;
        try {
            dir = new File(ctx.getApplicationInfo().dataDir, "dyhide");
        } catch (Throwable t) {
            dir = new File("/data/user/0/" + ctx.getPackageName() + "/dyhide");
        }
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, FILE);
    }

    private static long stamp(File f) {
        long m = f.lastModified();
        long len = f.length();
        return (m << 20) ^ len;
    }

    private static String readAll(File f) {
        if (!f.exists()) return "";
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static JSONObject root(Context ctx) {
        String raw = readAll(file(ctx));
        if (raw.trim().isEmpty()) return new JSONObject();
        try {
            return new JSONObject(raw);
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    public static AiModels models(Context ctx) {
        refresh(ctx);
        AiModels m = cachedModels;
        return m == null ? AiModels.empty() : m;
    }

    public static AutoReplySettings auto(Context ctx) {
        refresh(ctx);
        AutoReplySettings a = cachedAuto;
        return a == null ? AutoReplySettings.defaults() : a;
    }

    private static void refresh(Context ctx) {
        File f = file(ctx);
        long st = stamp(f);
        if (st == cachedStamp && cachedModels != null) return;
        synchronized (LOCK) {
            st = stamp(f);
            if (st == cachedStamp && cachedModels != null) return;
            JSONObject r = root(ctx);
            try {
                cachedModels = AiModels.parse(r.optString(KEY_MODELS, ""));
            } catch (Throwable t) {
                cachedModels = AiModels.empty();
            }
            try {
                cachedAuto = AutoReplySettings.parse(r.optJSONObject(KEY_AUTO));
            } catch (Throwable t) {
                cachedAuto = AutoReplySettings.defaults();
            }
            cachedFlags = r.optJSONObject("flags");
            cachedStamp = st;
        }
    }

    /** 布尔开关存 ai.json 的 flags 节点（只回我关注的 = onlyFollowedReply 等）。 */
    public static boolean flag(Context ctx, String key, boolean def) {
        try {
            refresh(ctx);
            JSONObject flags = cachedFlags;
            return flags == null ? def : flags.optBoolean(key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    public static void setFlag(Context ctx, String key, boolean value) {
        synchronized (LOCK) {
            JSONObject r = root(ctx);
            JSONObject flags = r.optJSONObject("flags");
            if (flags == null) flags = new JSONObject();
            try {
                flags.put(key, value);
                r.put("flags", flags);
            } catch (Throwable ignored) {
            }
            write(ctx, r);
            cachedStamp = -1L;
        }
    }

    public static void saveModels(Context ctx, AiModels models) {
        synchronized (LOCK) {
            JSONObject r = root(ctx);
            try {
                r.put(KEY_MODELS, models.serialize());
            } catch (Throwable ignored) {
            }
            write(ctx, r);
            cachedStamp = -1L;
        }
    }

    public static void saveAuto(Context ctx, AutoReplySettings auto) {
        synchronized (LOCK) {
            JSONObject r = root(ctx);
            try {
                r.put(KEY_AUTO, auto.toJson());
            } catch (Throwable ignored) {
            }
            write(ctx, r);
            cachedStamp = -1L;
        }
    }

    private static void write(Context ctx, JSONObject root) {
        File f = file(ctx);
        File tmp = new File(f.getParentFile(), FILE + ".tmp");
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            out.write(root.toString().getBytes("UTF-8"));
            out.flush();
            out.close();
            out = null;
            if (f.exists() && !f.delete()) {
                // 删不掉就直写，至少不丢新配置
            }
            if (!tmp.renameTo(f)) {
                FileOutputStream direct = new FileOutputStream(f);
                try {
                    direct.write(root.toString().getBytes("UTF-8"));
                } finally {
                    direct.close();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                if (out != null) out.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
