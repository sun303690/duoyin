package com.secret.dyhide.ai;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 关注关系缓存。抖音的 User 模型带 follow_status（0 未关注 / 1 已关注 / 2 互关），
 * feed 里选中的作者、私信行的 ext 都能拿到，不必拉关注列表。
 * 只缓存「确定的」结论，未知一律返回 null —— 调用方按策略决定放不放行。
 */
public final class Relations {

    private static final int MAX = 500;
    private static final Map<String, Boolean> CACHE = new LinkedHashMap<String, Boolean>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > MAX;
        }
    };

    private Relations() {
    }

    /** follow_status: 0 未关注，1 已关注，2 互关；越界值视为未知。 */
    public static void remember(String uid, int status) {
        if (uid == null || uid.isEmpty() || "null".equals(uid)) return;
        if (status < 0 || status > 2) return;
        synchronized (CACHE) {
            CACHE.put(uid, status >= 1);
        }
    }

    public static void remember(String uid, Boolean followed) {
        if (uid == null || uid.isEmpty() || "null".equals(uid) || followed == null) return;
        synchronized (CACHE) {
            CACHE.put(uid, followed);
        }
    }

    /** null = 不知道。 */
    public static Boolean known(String uid) {
        if (uid == null || uid.isEmpty()) return null;
        synchronized (CACHE) {
            return CACHE.get(uid);
        }
    }

    /** 从抖音 User 对象读关注状态：41.x 的字段是驼峰的 followStatus（无 getter），旧版是 follow_status。 */
    public static Boolean fromUser(Object user) {
        if (user == null) return null;
        String uid = string(invoke(user, "getUid"));
        if (uid == null) uid = string(field(user, "uid"));
        Boolean result = status(field(user, "followStatus"));
        if (result == null) result = status(field(user, "follow_status"));
        if (result == null) result = status(invoke(user, "getFollowStatus"));
        if (result != null) remember(uid, result);
        return result;
    }

    private static Boolean status(Object value) {
        if (!(value instanceof Number)) return null;
        int n = ((Number) value).intValue();
        return (n < 0 || n > 2) ? null : Boolean.valueOf(n >= 1);
    }

    /** 从私信行的 ext JSON 读关注状态，失败返回 null。 */
    public static Boolean fromExt(String ext) {
        if (ext == null || ext.trim().isEmpty()) return null;
        try {
            org.json.JSONObject json = new org.json.JSONObject(ext);
            int status = json.has("follow_status") ? json.optInt("follow_status", -1)
                    : json.has("followStatus") ? json.optInt("followStatus", -1) : -1;
            if (status < 0 || status > 2) return null;
            return status >= 1;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object invoke(Object target, String name) {
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                java.lang.reflect.Method m = c.getDeclaredMethod(name);
                m.setAccessible(true);
                return m.invoke(target);
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static Object field(Object target, String name) {
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static String string(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
