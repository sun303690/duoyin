package com.secret.dyhide.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import com.secret.dyhide.bridge.Hook;
import com.secret.dyhide.bridge.Param;
import com.secret.dyhide.bridge.Xp;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 在别人视频下发新评论（DouAi 的 AutoCommentHook + NativeCommentPublisher 非 reply 分支）。
 * 全部按抖音 41.0.0 的规则表命名，缺一个就整条功能不装，日志点名缺哪个：
 *
 *   选中视频：VideoViewHolder.onViewHolderSelected(I)V      （字段 z = rootView）
 *   图片作品：FeedImageViewHolder.onPageSelected()V         （字段 f = rootView）
 *   上下文：  LX/10U1.LIZ(Aweme) → LX/11us
 *   发布：    CommentPublishRequest.LJIILLIIL(LX/11tW)Z
 *             LX/11tW{a=正文, y=上下文, n=来源标记}
 *   回调：    LJIJI(LX/11tX;LX/11tW;)V 成功 / LJIJ(Ljava/lang/Exception;)V 失败
 */
public final class AutoComment {

    private static final String T_VIDEO_HOLDER = "com.ss.android.ugc.aweme.feed.adapter.VideoViewHolder";
    private static final String T_IMAGE_HOLDER = "com.ss.android.ugc.aweme.feed.adapter.FeedImageViewHolder";
    private static final String T_AWEME = "com.ss.android.ugc.aweme.feed.model.Aweme";
    private static final String T_USER = "com.ss.android.ugc.aweme.profile.model.User";
    private static final String T_REQUEST = "com.ss.android.ugc.aweme.comment.data.publish.CommentPublishRequest";
    private static final String T_CONTEXT_FACTORY = "X.10U1";
    private static final String T_ACCOUNT_PROXY = "com.ss.android.ugc.aweme.account.AccountProxyService";
    private static final String T_PLAY_DISPATCHER =
            "com.ss.android.ugc.aweme.feed.controller.refactor.impl_pm.PMPlayListenerDispatcherV2";
    private static final String M_PLAYING = "onPlaying";

    private static final String M_VIDEO_SELECTED = "onViewHolderSelected";
    private static final String M_IMAGE_SELECTED = "onPageSelected";
    private static final String M_SUBMIT = "LJIILLIIL";
    private static final String M_SUCCESS = "LJIJI";
    private static final String M_FAILURE = "LJIJ";
    private static final String M_CONTEXT = "LIZ";
    private static final String M_AWEME = "getAweme";
    private static final String M_AID = "getAid";
    private static final String M_DESC = "getDesc";
    private static final String M_AUTHOR = "getAuthor";
    private static final String M_IS_AD = "getIsAdAweme";
    private static final String M_UID = "getUid";
    private static final String M_NICK = "getNickname";

    private static final String F_VIDEO_ROOT = "z";
    private static final String F_IMAGE_ROOT = "f";
    private static final String F_AID = "aid";
    private static final String F_DESC = "desc";
    private static final String F_AUTHOR = "author";
    private static final String F_TEXT = "a";
    private static final String F_CONTEXT = "y";
    private static final String F_TAG = "n";

    private static final String TAG = "dyhide_auto";
    private static final String SEEN_FILE = "commented.txt";
    private static final int SEEN_MAX = 800;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "dyhide-auto-comment");
        t.setDaemon(true);
        return t;
    });
    private static final ChatClient CLIENT = new ChatClient();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<String> SEEN = Collections.synchronizedSet(new LinkedHashSet<String>());
    private static final Set<String> IN_FLIGHT = Collections.synchronizedSet(new LinkedHashSet<String>());
    /** schedule() 被调起的次数，用来区分「hook 没触发」和「触发了但被跳过」 */
    private static volatile int TRIGGERED;
    /** 同一作品重复触发被忽略的次数（onViewHolderSelected + onPlaying 会各来一次） */
    private static volatile int IN_FLIGHT_HITS;
    private static final Map<String, Long> AUTHOR_LAST = Collections.synchronizedMap(
            new LinkedHashMap<String, Long>());
    private static final Map<Object, String> PENDING = Collections.synchronizedMap(
            new WeakHashMap<Object, String>());
    /**
     * 选中那一刻就把评论上下文（X.10U1.LIZ(aweme)）算出来存着。
     * 54.0：AI 生成有 2-5 秒网络耗时，等生成完视频早划走了，那时再 invoke
     * 可能拿不到上下文；点进去之前拿到的一定是有效对象。
     */
    private static final Map<String, Object> CONTEXTS = Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, Object>(32, 0.75f, false) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Object> e) {
                    return size() > 64;
                }
            });
    private static final int[] DAILY = {0, 0};

    private static volatile java.lang.ref.WeakReference<Object> CURRENT = new java.lang.ref.WeakReference<Object>(null);
    private static volatile java.lang.ref.WeakReference<Object> LAST_HOLDER =
            new java.lang.ref.WeakReference<Object>(null);
    private static volatile boolean LAST_VIDEO = true;
    private static volatile String CURRENT_AID = "";
    private static Context host;
    private static volatile boolean ready;

    private static Class<?> awemeCls, userCls, modelCls, requestCls;
    private static Constructor<?> modelCtor, requestCtor;
    private static Method awemeOf, aidOf, descOf, authorOf, isAdOf, uidOf, nickOf,
            contextOf, submit, submitSuccess, submitFailure, accountService, currentUser;
    private static Field videoRoot, imageRoot, textField, contextField, tagField;
    /** 抖音部分版本把 Aweme 的 getter 删了（实测无 getDesc），改读同名字段。 */
    private static Field aidF, descF, authorF;

    private AutoComment() {
    }

    public static boolean ready() {
        return ready;
    }

    private static volatile String lastError = "";

    /** 面板「运行状态」用：为什么没装、装到哪一步。 */
    public static String status() {
        if (ready) {
            return "自动评论：就绪（已评论 " + DAILY[0] + " 条，去重表 " + SEEN.size() + " 条）";
        }
        return "自动评论：未安装" + (lastError.isEmpty() ? "（插件未加载）" : " — " + lastError);
    }

    public static void attach(Context ctx) {
        if (ctx != null) host = ctx;
    }

    // ------------------------------------------------------------------ 安装

    public static void install(ClassLoader cl, Context ctx) {
        host = ctx;
        try {
            awemeCls = Class.forName(T_AWEME, false, cl);
            userCls = Class.forName(T_USER, false, cl);
            requestCls = Class.forName(T_REQUEST, false, cl);

            Class<?> videoCls = Class.forName(T_VIDEO_HOLDER, false, cl);
            Class<?> imageCls = Class.forName(T_IMAGE_HOLDER, false, cl);
            Method videoSelected = videoCls.getMethod(M_VIDEO_SELECTED, int.class);
            Method imageSelected = imageCls.getMethod(M_IMAGE_SELECTED);
            videoRoot = findField(videoCls, F_VIDEO_ROOT);
            imageRoot = findField(imageCls, F_IMAGE_ROOT);
            awemeOf = findMethod(videoCls, M_AWEME);
            Method imageAweme = findMethod(imageCls, M_AWEME);
            if (awemeOf.getReturnType() != imageAweme.getReturnType()
                    || awemeOf.getReturnType() != awemeCls) {
                throw new IllegalStateException("getAweme 返回类型不是 Aweme");
            }
            aidOf = methodOrNull(awemeCls, M_AID);
            aidF = aidOf == null ? fieldOrNull(awemeCls, F_AID) : null;
            require(aidOf != null || aidF != null, T_AWEME + "#getAid / 字段 aid");

            descOf = methodOrNull(awemeCls, M_DESC);
            descF = descOf == null ? fieldOrNull(awemeCls, F_DESC) : null;
            require(descOf != null || descF != null, T_AWEME + "#getDesc / 字段 desc");

            authorOf = methodOrNull(awemeCls, M_AUTHOR);
            authorF = authorOf == null ? fieldOrNull(awemeCls, F_AUTHOR) : null;
            require(authorOf != null || authorF != null, T_AWEME + "#getAuthor / 字段 author");

            isAdOf = methodOrNull(awemeCls, M_IS_AD);   // 缺失不影响安装，只少一道广告过滤
            Xp.log("[ai] Aweme 取值方式 aid=" + (aidOf != null ? "方法" : "字段")
                    + " desc=" + (descOf != null ? "方法" : "字段")
                    + " author=" + (authorOf != null ? "方法" : "字段")
                    + " isAd=" + (isAdOf != null ? "方法" : "缺失"));
            uidOf = findMethod(userCls, M_UID);
            nickOf = findMethod(userCls, M_NICK);

            Class<?> contextFactory = Class.forName(T_CONTEXT_FACTORY, false, cl);
            contextOf = findMethod(contextFactory, M_CONTEXT, awemeCls);

            // CommentPublishRequest 的提交/回调，用「名字 + 返回类型」锚定，参数类型从方法本身取
            submit = null;
            for (Method m : allMethods(requestCls)) {
                if (M_SUBMIT.equals(m.getName()) && m.getReturnType() == boolean.class
                        && m.getParameterTypes().length == 1) {
                    if (submit != null) throw new IllegalStateException("LJIILLIIL 有多个重载");
                    submit = m;
                }
            }
            if (submit == null) throw new IllegalStateException("缺少 " + T_REQUEST + "#" + M_SUBMIT);
            if (!submit.isAccessible()) submit.setAccessible(true);
            modelCls = submit.getParameterTypes()[0];
            modelCtor = modelCls.getDeclaredConstructor();
            modelCtor.setAccessible(true);
            requestCtor = requestCls.getDeclaredConstructor();
            requestCtor.setAccessible(true);
            textField = findField(modelCls, F_TEXT);
            contextField = findField(modelCls, F_CONTEXT);
            tagField = findField(modelCls, F_TAG);

            for (Method m : allMethods(requestCls)) {
                if (M_SUCCESS.equals(m.getName()) && m.getParameterTypes().length == 2) {
                    submitSuccess = m;
                } else if (M_FAILURE.equals(m.getName()) && m.getParameterTypes().length == 1) {
                    submitFailure = m;
                }
            }
            if (submitSuccess == null) throw new IllegalStateException("缺少成功回调 " + M_SUCCESS);
            if (submitFailure == null) throw new IllegalStateException("缺少失败回调 " + M_FAILURE);
            submitSuccess.setAccessible(true);
            submitFailure.setAccessible(true);

            Class<?> proxy = Class.forName(T_ACCOUNT_PROXY, false, cl);
            accountService = findMethod(proxy, "userService");
            currentUser = findMethod(accountService.getReturnType(), "getCurUser");

            loadSeen();

            Xp.hookMethod(videoSelected, new Hook() {
                @Override protected void afterHookedMethod(Param p) {
                    final Object owner = p.thisObject;       // DouAi 同样 post 到主线程，避免在布局阶段重入
                    MAIN.post(() -> schedule(owner, true));
                }
            });
            Xp.hookMethod(imageSelected, new Hook() {
                @Override protected void afterHookedMethod(Param p) {
                    final Object owner = p.thisObject;
                    MAIN.post(() -> schedule(owner, false));
                }
            });
            Xp.hookMethod(submitSuccess, new Hook() {
                @Override protected void afterHookedMethod(Param p) {
                    String v = PENDING.remove(p.thisObject);
                    if (v != null) {
                        int bar = v.indexOf('\u0001');
                        Xp.log("[ai] 评论发布成功: " + clip(bar >= 0 ? v.substring(bar + 1) : v));
                    }
                }
            });
            Xp.hookMethod(submitFailure, new Hook() {
                @Override protected void afterHookedMethod(Param p) {
                    String v = PENDING.remove(p.thisObject);
                    if (v != null) {
                        int bar = v.indexOf('\u0001');
                        String key = bar > 0 ? v.substring(0, bar) : "";
                        String text = bar >= 0 ? v.substring(bar + 1) : v;
                        if (!key.isEmpty()) unmarkSeen(key);   // 失败不记账，下次还能重试
                        Object err = p.args.length > 0 ? p.args[0] : null;
                        Xp.log("[ai] 评论发布失败: " + clip(text) + " · " + (err == null ? "?"
                                : String.valueOf(err)));
                    }
                }
            });
            // DouAi 的第三条触发路：onViewHolderSelected 没打过来时，由播放器回调按 aid 补一次
            try {
                Class<?> playCls = Class.forName(T_PLAY_DISPATCHER, false, cl);
                Method playing = findMethod(playCls, M_PLAYING, String.class);
                Xp.hookMethod(playing, new Hook() {
                    @Override protected void afterHookedMethod(Param p) {
                        Object aid = p.args.length > 0 ? p.args[0] : null;
                        if (!(aid instanceof String)) return;
                        Object holder = LAST_HOLDER.get();
                        if (holder == null) return;
                        try {
                            Object aweme = awemeOf.invoke(holder);
                            if (aweme == null) return;
                            if (!aid.equals(String.valueOf(read(aweme, aidOf, aidF)))) return;
                        } catch (Throwable ignored) {
                            return;
                        }
                        schedule(holder, LAST_VIDEO);
                    }
                });
                Xp.log("[ai] 播放器兜底就绪（" + M_PLAYING + "）");
            } catch (Throwable t) {
                Xp.log("[ai] 播放器兜底未安装（不影响主链路）: " + t);
            }

            ready = true;
            Xp.log("[ai] 自动评论就绪（发布模型 " + modelCls.getName()
                    + " · 视频选中 " + videoSelected.getDeclaringClass().getSimpleName()
                    + "#" + videoSelected.getName()
                    + " · 图文选中 " + imageSelected.getDeclaringClass().getSimpleName()
                    + "#" + imageSelected.getName() + "）");
        } catch (Throwable t) {
            ready = false;
            lastError = String.valueOf(t);
            Xp.log("[ai] 自动评论未安装: " + t);
        }
    }

    private static java.util.List<Method> allMethods(Class<?> cls) {
        java.util.List<Method> out = new java.util.ArrayList<Method>();
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                m.setAccessible(true);
                out.add(m);
            }
        }
        return out;
    }

    /** 本类只按名字找，不猜形状：找不到就抛，让安装阶段明确失败。 */
    private static Field findField(Class<?> cls, String name) throws NoSuchFieldException {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(cls.getName() + "#" + name);
    }

    private static void require(boolean ok, String what) throws NoSuchMethodException {
        if (!ok) throw new NoSuchMethodException(what);
    }

    private static Method methodOrNull(Class<?> cls, String name, Class<?>... params) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static Field fieldOrNull(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    /** getter 优先，其次同名实例字段；两者都没有的情况在安装阶段就拦掉了。 */
    private static Object read(Object target, Method getter, Field field) throws Exception {
        return getter != null ? getter.invoke(target) : field.get(target);
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params)
            throws NoSuchMethodException {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodException(cls.getName() + "#" + name);
    }

    // ------------------------------------------------------------------ 选中 → 排队

    private static void schedule(Object holder, boolean video) {
        Context ctx = host;
        if (ctx == null || holder == null) return;
        // 触发计数：确认 hook 到底有没有被调起来（前 3 次全打，之后每 20 次打一条）
        TRIGGERED++;
        if (TRIGGERED <= 3 || TRIGGERED % 20 == 0) {
            Xp.log("[ai] 触发#" + TRIGGERED + " video=" + video
                    + " holder=" + holder.getClass().getSimpleName());
        }
        final AutoReplySettings setting = AiStore.auto(ctx);
        if (!setting.commentEnabled) {
            logOnce("skip-off", "[ai] 自动评论跳过[关闭] 面板里没打开自动评论");
            return;
        }
        try {
            Object aweme = awemeOf.invoke(holder);
            if (aweme == null) {
                logOnce("skip-aweme", "[ai] 自动评论跳过[无作品] ViewHolder.getAweme() 是 null");
                return;
            }
            String aid = String.valueOf(read(aweme, aidOf, aidF));
            if (aid.isEmpty() || "null".equals(aid)) {
                logOnce("skip-aid", "[ai] 自动评论跳过[无aid] 作品没有 aid");
                return;
            }
            LAST_HOLDER = new java.lang.ref.WeakReference<Object>(holder);
            LAST_VIDEO = video;
            // 现在就取评论上下文（此视频还在屏幕上，一定有效），生成完直接用
            try {
                Object c0 = contextOf.invoke(null, aweme);
                if (c0 != null) CONTEXTS.put(aid, c0);
            } catch (Throwable ignored) {
            }
            if (isAdOf != null && Boolean.TRUE.equals(isAdOf.invoke(aweme))) {
                logOnce("skip-ad", "[ai] 自动评论跳过[广告] aid=" + aid);
                return;
            }

            View root = (View) (video ? videoRoot : imageRoot).get(holder);
            if (root == null || !root.isAttachedToWindow() || !root.isShown()) {
                logOnce("skip-view", "[ai] 自动评论跳过[视图不可见] root=" + (root != null)
                        + " attached=" + (root != null && root.isAttachedToWindow())
                        + " shown=" + (root != null && root.isShown()));
                return;
            }

            Object author = read(aweme, authorOf, authorF);
            String authorUid = author == null ? "" : String.valueOf(uidOf.invoke(author));
            String nickname = author == null ? "" : String.valueOf(nickOf.invoke(author));
            if (authorUid.isEmpty() || "null".equals(authorUid)) {
                logOnce("skip-author", "[ai] 自动评论跳过[无作者] aid=" + aid);
                return;
            }
            if (authorUid.equals(ownUid())) {
                logOnce("skip-self", "[ai] 自动评论跳过[自己的作品] aid=" + aid);
                return;
            }

            Boolean followed = Relations.fromUser(author);
            if (AiStore.flag(ctx, "onlyFollowedComment", true)) {
                if (followed == null) {
                    logOnce("skip-unknown-follow",
                            "[ai] 自动评论跳过[关注状态未知] 作者 @" + nickname + " uid=" + authorUid
                                    + " · followStatus 读数失败，可关掉「只评论我关注的」");
                    return;
                }
                if (!followed) {
                    logOnce("skip-not-followed",
                            "[ai] 自动评论跳过[未关注] 作者 @" + nickname + "（只评论我关注的）");
                    return;
                }
            }

            CURRENT = new java.lang.ref.WeakReference<Object>(aweme);
            CURRENT_AID = aid;

            String key = authorUid + "|" + aid;
            synchronized (SEEN) {
                if (SEEN.contains(key)) {
                    logOnce("skip-seen:" + key, "[ai] 自动评论跳过[已评论过] aid=" + aid);
                    return;
                }
            }
            if (!IN_FLIGHT.add(key)) {
                IN_FLIGHT_HITS++;
                if (IN_FLIGHT_HITS % 20 == 1) {
                    Xp.log("[ai] 重复触发#" + IN_FLIGHT_HITS + "（同一作品还有一条在生成，忽略）");
                }
                return;
            }
            if (!allowToday(setting)) {
                IN_FLIGHT.remove(key);
                logOnce("skip-daily", "[ai] 自动评论跳过[今日额度用尽] 已发 " + DAILY[0] + " 条，上限 "
                        + setting.commentDaily);
                return;
            }
            Long last = AUTHOR_LAST.get(authorUid);
            long now = System.currentTimeMillis();
            if (last != null && now - last < setting.commentAuthorCooldown * 60000L) {
                IN_FLIGHT.remove(key);
                long left = (setting.commentAuthorCooldown * 60000L - (now - last)) / 60000L + 1;
                logOnce("skip-cool:" + authorUid, "[ai] 自动评论跳过[作者冷却中] @" + nickname
                        + " 还需 " + left + " 分钟（同作者冷却 " + setting.commentAuthorCooldown + " 分钟）");
                return;
            }

            String desc = String.valueOf(read(aweme, descOf, descF));
            if ("null".equals(desc)) desc = "";
            final String title = desc;
            final String nick = nickname;
            WORKER.execute(() -> generateAndPost(aweme, key, aid, title.trim(), nick, setting));
        } catch (Throwable t) {
            Xp.log("[ai] 自动评论选中处理异常: " + t);
        }
    }

    private static void generateAndPost(Object aweme, String key, String aid, String title,
            String nickname, AutoReplySettings setting) {
        try {
            int delay = Math.min(setting.commentDelaySeconds, 3);   // 54.0：上限 3 秒，避免排队扎堆
            if (delay > 0) Thread.sleep(delay * 1000L);
            if (!AiStore.auto(host).commentEnabled) {
                IN_FLIGHT.remove(key);
                return;
            }
            AiModelConfig cfg = AiStore.models(host).forKind(AiModels.KIND_COMMENT);
            if (cfg == null) {
                Xp.log("[ai] 自动评论跳过：没有可用模型");
                IN_FLIGHT.remove(key);
                return;
            }
            String question = "作者：" + (nickname.isEmpty() ? "未知" : nickname)
                    + "\n标题/文案：" + (title.isEmpty() ? "（无文案）" : title);
            String text = CLIENT.reply("comment-" + aid, question, cfg, setting.commentPrompt);
            text = tidy(text);
            if (text.isEmpty()) {
                IN_FLIGHT.remove(key);
                return;
            }
            final String out = text;
            MAIN.post(() -> publish(aweme, key, out));
        } catch (Throwable t) {
            Xp.log("[ai] 自动评论生成失败: " + t.getMessage());
            IN_FLIGHT.remove(key);
        }
    }

    private static String tidy(String raw) {
        if (raw == null) return "";
        String s = raw.trim().replace("\n", " ");
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() > 2) s = s.substring(1, s.length() - 1);
        s = s.replaceAll("^评论[:：]\\s*", "");
        if (s.length() > 60) s = s.substring(0, 60);
        return s.trim();
    }

    // ------------------------------------------------------------------ 发布

    private static void publish(Object aweme, String key, String text) {
        try {
            String aid = key.substring(key.indexOf('|') + 1);
            if (!aid.equals(CURRENT_AID)) {
                // 54.0：不再因为「已滑走」放弃。评论绑定的是 aweme 对象本身，滑走只影响界面，
                // 不影响这条视频的评论区；以前直接 return，用户刷得快时几乎一条都发不出去。
                logOnce("moved-ok-" + key, "[ai] 目标已不在当前页，仍按作品原对象发布 aid=" + aid);
            }
            Object context = CONTEXTS.remove(aid);
            if (context == null) context = contextOf.invoke(null, aweme);
            if (context == null) throw new IllegalStateException("评论上下文为空");
            Object model = modelCtor.newInstance();
            textField.set(model, text);
            contextField.set(model, context);
            tagField.set(model, TAG);
            Object request = requestCtor.newInstance();
            PENDING.put(request, key + "\u0001" + text);
            boolean accepted = Boolean.TRUE.equals(submit.invoke(request, model));
            IN_FLIGHT.remove(key);
            String authorKey = key.substring(0, key.indexOf('|'));
            if (accepted) {
                markSeen(key);
                AUTHOR_LAST.put(authorKey, System.currentTimeMillis());
                DAILY[0]++;
            } else {
                Xp.log("[ai] 提交未被接受（不计入已评论，稍后可重试）: " + clip(text));
            }
            Xp.log("[ai] 提交评论" + (accepted ? "" : "（原生返回 false）") + ": " + clip(text));
            MAIN.postDelayed(() -> PENDING.remove(request), 120000L);
        } catch (Throwable t) {
            IN_FLIGHT.remove(key);
            Xp.log("[ai] 提交评论异常: " + t);
        }
    }

    private static String ownUid() {
        try {
            Object service = accountService.invoke(null);
            if (service == null) return "";
            Object user = currentUser.invoke(service);
            if (user == null) return "";
            return String.valueOf(uidOf.invoke(user));
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean allowToday(AutoReplySettings setting) {
        String day = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                .format(new java.util.Date());
        if (!day.equals(DAILY_DAY)) {
            DAILY_DAY = day;
            DAILY[0] = 0;
        }
        return setting.commentDaily <= 0 || DAILY[0] < setting.commentDaily;
    }

    private static volatile String DAILY_DAY = "";

    // ------------------------------------------------------------------ 去重落盘

    private static File seenFile() {
        Context ctx = host;
        if (ctx == null) return null;
        File dir;
        try {
            dir = new File(ctx.getApplicationInfo().dataDir, "dyhide");
        } catch (Throwable t) {
            dir = new File("/data/user/0/" + ctx.getPackageName() + "/dyhide");
        }
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, SEEN_FILE);
    }

    private static void loadSeen() {
        File f = seenFile();
        if (f == null || !f.exists()) return;
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1 && out.size() < 256 * 1024) out.write(buf, 0, n);
            for (String line : out.toString("UTF-8").split("\n")) {
                String s = line.trim();
                if (!s.isEmpty()) SEEN.add(s);
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void markSeen(String key) {
        synchronized (SEEN) {
            SEEN.add(key);
            while (SEEN.size() > SEEN_MAX) {
                java.util.Iterator<String> it = SEEN.iterator();
                if (!it.hasNext()) break;
                it.next();
                it.remove();
            }
        }
        persistSeen();
    }

    /** 提交失败时撤销记账，让同一条作品下次还能再试 */
    private static void unmarkSeen(String key) {
        synchronized (SEEN) {
            SEEN.remove(key);
        }
        persistSeen();
    }

    private static void persistSeen() {
        File f = seenFile();
        if (f == null) return;
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(f, false);
            StringBuilder sb = new StringBuilder();
            synchronized (SEEN) {
                for (String s : SEEN) sb.append(s).append('\n');
            }
            out.write(sb.toString().getBytes("UTF-8"));
        } catch (Throwable ignored) {
        } finally {
            try {
                if (out != null) out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void forgetHistory() {
        synchronized (SEEN) {
            SEEN.clear();
        }
        markSeen("seed|0");
        synchronized (SEEN) {
            SEEN.remove("seed|0");
        }
    }

    private static final java.util.Set<String> LOGGED = java.util.Collections.synchronizedSet(
            new java.util.LinkedHashSet<String>());

    /** 同一原因只记一次，避免刷屏。 */
    private static void logOnce(String key, String message) {
        if (LOGGED.size() > 64) LOGGED.clear();
        if (LOGGED.add(key)) Xp.log(message);
    }

    private static String clip(String s) {
        String v = s.replace('\n', ' ');
        return v.length() > 40 ? v.substring(0, 40) + "…" : v;
    }
}
