package com.secret.dyhide.ai;

import android.content.ContentValues;
import android.content.Context;

import com.secret.dyhide.bridge.Hook;
import com.secret.dyhide.bridge.Param;
import com.secret.dyhide.bridge.Xp;

import org.json.JSONObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 私信自动回复。链路严格照 DouAi 在抖音 41.0.0 上的验证结果：
 *
 *   收：AbsDBProxy.insert(String,String,ContentValues) —— 落库成功后读该行
 *   发：IBeanCreateModel.createMessageBuilder() → Builder{msgType(7),content(json),conversation,build}
 *       → new SendMsgHandler(IMSdkContext, IRequestListener).send(Message, Map)
 *   会话：ConversationListModel.getConversation(id)（miss 再 getConversationAsync）
 *   自己：IMSdkContext.getUid()
 *
 * 不做兜底：类名/方法名对不上就记日志跳过（缺哪个一眼能看到）。
 * 抖音 41.0.0 的 TextContent 构造是 LJJLIIIJLLLLLLLZ(String)，换成候选数组，改了名会在日志里报缺。
 */
public final class ImAutoReply {

    public static final String T_IMSdkContext = "com.bytedance.im.core.mi.IMSdkContext";
    public static final String T_DBProxy = "com.bytedance.im.core.internal.db.base.AbsDBProxy";
    public static final String T_ConvList = "com.bytedance.im.core.model.ConversationListModel";
    public static final String T_BeanFactory = "com.bytedance.im.core.client.mi.IBeanCreateModel";
    public static final String T_Builder = "com.bytedance.im.core.model.Message$Builder";
    public static final String T_TextContent = "com.ss.android.ugc.aweme.im.sdk.chat.model.TextContent";
    public static final String T_SendHandler = "com.bytedance.im.core.internal.link.handler.sendmsg.SendMsgHandler";
    public static final String T_Listener = "com.bytedance.im.core.client.callback.IRequestListener";

    /** 41.0.0 实测名；其他版本若不同，按候选补在这里。 */
    private static final String[] TEXT_CONTENT_FACTORY = {"LJJLIIIJLLLLLLLZ", "LJ", "LIZ", "createTextContent"};

    private static final ChatClient CLIENT = new ChatClient();
    private static final Random RANDOM = new Random();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "dyhide-ai-reply");
        t.setDaemon(true);
        return t;
    });
    private static final Set<String> SEEN = Collections.synchronizedSet(new LinkedHashSet<String>());
    private static final Map<String, Long> LAST_REPLY = Collections.synchronizedMap(
            new LinkedHashMap<String, Long>());
    private static final Map<String, int[]> DAILY = Collections.synchronizedMap(
            new LinkedHashMap<String, int[]>());

    private static volatile Object sdk;
    private static volatile Context host;
    private static volatile boolean ready;

    private static Method mUid, mBean, mConversations, mConvGet, mConvGetAsync, mBuilderCreate,
            mBuilderType, mBuilderContent, mBuilderConversation, mBuilderBuild, mSend, mTextFactory;
    private static Constructor<?> sendCtor;
    private static Class<?> listenerCls;

    private ImAutoReply() {
    }

    public static boolean ready() {
        return ready;
    }

    /** Application.attach 之后才拿得到宿主 Context，后补一次即可。 */
    public static void attach(Context ctx) {
        if (ctx != null) host = ctx;
    }

    // ------------------------------------------------------------------ 安装

    public static void install(ClassLoader cl, Context ctx) {
        host = ctx;
        try {
            Class<?> sdkCls = Class.forName(T_IMSdkContext, false, cl);
            Class<?> dbCls = Class.forName(T_DBProxy, false, cl);
            Class<?> convCls = Class.forName(T_ConvList, false, cl);
            Class<?> beanCls = Class.forName(T_BeanFactory, false, cl);
            Class<?> builderCls = Class.forName(T_Builder, false, cl);
            Class<?> textCls = Class.forName(T_TextContent, false, cl);
            Class<?> sendCls = Class.forName(T_SendHandler, false, cl);
            listenerCls = Class.forName(T_Listener, false, cl);

            mUid = sdkCls.getMethod("getUid");
            mBean = sdkCls.getMethod("getBeanCreateService");
            mConversations = sdkCls.getMethod("getConversationListModel");
            mConvGet = convCls.getMethod("getConversation", String.class);
            mConvGetAsync = convCls.getMethod("getConversationAsync", String.class, listenerCls);
            mBuilderCreate = beanCls.getMethod("createMessageBuilder");
            mBuilderType = builderCls.getMethod("msgType", int.class);
            mBuilderContent = builderCls.getMethod("content", String.class);
            mBuilderConversation = builderCls.getMethod("conversation",
                    Class.forName("com.bytedance.im.core.model.Conversation", false, cl));
            mBuilderBuild = builderCls.getMethod("build");
            mSend = sendCls.getMethod("send",
                    Class.forName("com.bytedance.im.core.model.Message", false, cl), Map.class);
            sendCtor = sendCls.getConstructor(sdkCls, listenerCls);
            mTextFactory = findTextFactory(textCls);

            if (mTextFactory == null) {
                Xp.log("[ai] TextContent 工厂一个都没匹配到，自动回复发不出——把新方法名补进 TEXT_CONTENT_FACTORY");
            }

            // 拿 IMSdkContext 实例：会话列表模型被读取时，this 就是它
            Xp.hookMethod(mConversations, new Hook() {
                @Override protected void afterHookedMethod(Param p) {
                    if (p.thisObject != null) sdk = p.thisObject;
                }
            });

            // 收：消息表落库
            Method insert = null;
            for (Method m : dbCls.getDeclaredMethods()) {
                if (!"insert".equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 3 && pt[0] == String.class && pt[2] == ContentValues.class) {
                    insert = m;
                    break;
                }
            }
            if (insert == null) {
                Xp.log("[ai] AbsDBProxy.insert 没找到，收消息失败");
            } else {
                insert.setAccessible(true);
                Xp.hookMethod(insert, new Hook() {
                    @Override protected void afterHookedMethod(Param p) {
                        try {
                            Object table = p.args.length > 0 ? p.args[0] : null;
                            if (!"msg".equals(table)) return;
                            ContentValues row = p.args.length > 2 && p.args[2] instanceof ContentValues
                                    ? new ContentValues((ContentValues) p.args[2]) : null;
                            if (row == null) return;
                            Object id = p.getResult();
                            if (!(id instanceof Number) || ((Number) id).longValue() < 0) return;
                            onRow(row);
                        } catch (Throwable t) {
                            Xp.log("[ai] 收消息处理异常: " + t);
                        }
                    }
                });
            }
            ready = true;
            Xp.log("[ai] 私信自动回复就绪（收=" + (insert != null) + " 发=" + (mTextFactory != null) + "）");
        } catch (Throwable t) {
            ready = false;
            Xp.log("[ai] 安装失败: " + t);
        }
    }

    private static Method findTextFactory(Class<?> cls) {
        for (String name : TEXT_CONTENT_FACTORY) {
            try {
                Method m = cls.getDeclaredMethod(name, String.class);
                m.setAccessible(true);
                if (cls.isAssignableFrom(m.getReturnType())) return m;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 收

    private static void onRow(ContentValues row) {
        Context ctx = host;
        if (ctx == null) return;
        AutoReplySettings setting = AiStore.auto(ctx);
        if (!setting.replyEnabled) return;

        String convId = row.getAsString("conversation_id");
        String serverId = row.getAsString("msg_server_id");
        Long sender = row.getAsLong("sender");
        Integer type = row.getAsInteger("type");
        Integer convType = row.getAsInteger("conversation_type");
        Long created = row.getAsLong("created_time");

        if (convId == null || convId.isEmpty()) return;
        if (serverId == null || !serverId.matches("[1-9][0-9]*")) return;   // 本地消息不回
        if (type == null || type != 7) return;                              // 只回文本
        if (convType == null || convType != 1) return;                      // 只回单聊
        if (sender == null || sender <= 0) return;

        long own = ownUid();
        if (own <= 0 || sender.longValue() == own) return;

        if (AiStore.flag(ctx, "onlyFollowedReply", true)) {
            String senderUid = String.valueOf(sender.longValue());
            Boolean followed = row.containsKey("ext")
                    ? Relations.fromExt(row.getAsString("ext")) : null;
            if (followed == null) followed = Relations.known(senderUid);
            if (followed == null) {
                if (!loggedOnce("reply-unknown-" + senderUid)) {
                    Xp.log("[ai] 私信跳过：发送者 " + senderUid + " 的关注状态未知");
                }
                return;
            }
            if (!followed) return;                                      // 只回我关注的人
        }

        long ms = created == null ? 0 : created;
        if (ms > 0 && ms < 100000000000L) ms *= 1000;
        if (ms > 0 && ms < System.currentTimeMillis() - 60000L) return;     // 历史消息不回

        if (!SEEN.add(convId + "#" + serverId)) return;
        if (SEEN.size() > 2000) {
            synchronized (SEEN) {
                java.util.Iterator<String> it = SEEN.iterator();
                for (int i = 0; i < 500 && it.hasNext(); i++) {
                    it.next();
                    it.remove();
                }
            }
        }

        String text;
        try {
            JSONObject content = new JSONObject(row.getAsString("content"));
            text = content.optString("text", "").trim();
        } catch (Throwable t) {
            return;
        }
        if (text.isEmpty()) return;
        if (!setting.matches(text)) return;

        long now = System.currentTimeMillis();
        Long last = LAST_REPLY.get(convId);
        if (last != null && now - last < setting.cooldownMinutes * 60000L) return;
        if (!allowDaily(convId, setting, now)) return;

        final String finalConv = convId;
        final String finalText = text;
        final long finalSender = sender;
        WORKER.execute(() -> reply(finalConv, finalText, finalSender, setting));
    }

    private static final Set<String> LOGGED = Collections.synchronizedSet(new LinkedHashSet<String>());

    private static boolean loggedOnce(String key) {
        if (LOGGED.size() > 500) LOGGED.clear();
        return !LOGGED.add(key);
    }

    private static long ownUid() {
        Object s = sdk;
        if (s == null || mUid == null) return 0;
        try {
            Object v = mUid.invoke(s);
            return v instanceof Number ? ((Number) v).longValue() : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static boolean allowDaily(String convId, AutoReplySettings setting, long now) {
        String day = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                .format(new java.util.Date(now));
        int[] counters = DAILY.get(day);
        if (counters == null) {
            DAILY.clear();
            counters = new int[]{0, 0};
            DAILY.put(day, counters);
        }
        if (setting.dailyTotal > 0 && counters[1] >= setting.dailyTotal) return false;
        if (setting.dailyPerContact > 0) {
            String key = day + "|" + convId;
            int[] per = DAILY.get(key);
            if (per != null && per[0] >= setting.dailyPerContact) return false;
        }
        return true;
    }

    private static void countDaily(String convId, long now) {
        String day = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                .format(new java.util.Date(now));
        int[] counters = DAILY.get(day);
        if (counters == null) {
            counters = new int[]{0, 0};
            DAILY.put(day, counters);
        }
        counters[1]++;
        String key = day + "|" + convId;
        int[] per = DAILY.get(key);
        if (per == null) {
            per = new int[]{0};
            DAILY.put(key, per);
        }
        per[0]++;
    }

    // ------------------------------------------------------------------ 生成 + 发送

    private static void reply(String convId, String incoming, long sender, AutoReplySettings setting) {
        long delay = setting.minDelaySeconds;
        if (setting.maxDelaySeconds > setting.minDelaySeconds) {
            delay += RANDOM.nextInt(setting.maxDelaySeconds - setting.minDelaySeconds + 1);
        }
        try {
            Thread.sleep(delay * 1000L);
        } catch (InterruptedException e) {
            return;
        }

        AiModels models = AiStore.models(host);
        AiModelConfig cfg = models.forKind(AiModels.KIND_REPLY);
        if (cfg == null) {
            Xp.log("[ai] 自动回复跳过：没有可用模型配置");
            return;
        }
        String text;
        try {
            text = CLIENT.reply(convId, incoming, cfg,
                    setting.systemPrompt.isEmpty() ? null : setting.systemPrompt);
        } catch (Throwable t) {
            Xp.log("[ai] 生成失败: " + t.getMessage());
            return;
        }
        if (text == null || text.trim().isEmpty()) return;
        Xp.log("[ai] 自动回复 " + convId.substring(Math.max(0, convId.length() - 6))
                + " → " + text.length() + " 字");
        LAST_REPLY.put(convId, System.currentTimeMillis());
        countDaily(convId, System.currentTimeMillis());
        sendText(convId, text.trim());
    }

    private static void sendText(String convId, String text) {
        Object s = sdk;
        if (s == null) {
            Xp.log("[ai] 发送失败：还没拿到 IMSdkContext（先打开一次消息页）");
            return;
        }
        if (mTextFactory == null) {
            Xp.log("[ai] 发送失败：TextContent 工厂未匹配");
            return;
        }
        try {
            Object convModel = mConversations.invoke(s);
            Object conversation = mConvGet.invoke(convModel, convId);
            if (conversation == null) {
                conversation = resolveConversation(convModel, convId);
            }
            if (conversation == null) {
                Xp.log("[ai] 发送失败：会话未找到");
                return;
            }
            Object bean = mBean.invoke(s);
            Object builder = mBuilderCreate.invoke(bean);
            Object content = mTextFactory.invoke(null, text);
            String json = toJson(content);
            mBuilderType.invoke(builder, 7);
            mBuilderContent.invoke(builder, json);
            mBuilderConversation.invoke(builder, conversation);
            Object message = mBuilderBuild.invoke(builder);

            final AtomicBoolean done = new AtomicBoolean(false);
            Object callback = Proxy.newProxyInstance(listenerCls.getClassLoader(),
                    new Class<?>[]{listenerCls}, (proxy, method, args) -> {
                        String name = method.getName();
                        if ("toString".equals(name)) return "dyhideSend";
                        if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                        if ("equals".equals(name)) return proxy == (args == null ? null : args[0]);
                        if (("onSuccess".equals(name) || "onFailure".equals(name))
                                && done.compareAndSet(false, true)) {
                            Xp.log("[ai] 发送 " + ("onSuccess".equals(name) ? "成功" : "失败"));
                        }
                        return null;
                    });
            Object handler = sendCtor.newInstance(s, callback);
            mSend.invoke(handler, message, Collections.emptyMap());
        } catch (Throwable t) {
            Xp.log("[ai] 发送异常: " + t);
        }
    }

    private static String toJson(Object content) throws Exception {
        Class<?> gson = Class.forName("com.google.gson.Gson");
        Object instance = gson.getConstructor().newInstance();
        return (String) gson.getMethod("toJson", Object.class).invoke(instance, content);
    }

    private static Object resolveConversation(Object convModel, final String convId) {
        final Object[] out = new Object[1];
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        try {
            Object cb = Proxy.newProxyInstance(listenerCls.getClassLoader(),
                    new Class<?>[]{listenerCls}, (proxy, method, args) -> {
                        String name = method.getName();
                        if ("toString".equals(name)) return "dyhideConv";
                        if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                        if ("equals".equals(name)) return proxy == (args == null ? null : args[0]);
                        if (("onSuccess".equals(name) || "onFailure".equals(name)) && args != null
                                && args.length > 0 && "onSuccess".equals(name)) {
                            out[0] = args[0];
                        }
                        if ("onSuccess".equals(name) || "onFailure".equals(name)) latch.countDown();
                        return null;
                    });
            mConvGetAsync.invoke(convModel, convId, cb);
            if (!latch.await(8, java.util.concurrent.TimeUnit.SECONDS)) return null;
            return out[0];
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------ 面板自检

    /** 面板「测试模型」用：直接对模型发一句话，返回结果或异常文本。 */
    public static String test(AiModelConfig cfg, String prompt) {
        try {
            String r = new ChatClient().reply("dyhide-test-" + System.currentTimeMillis(), prompt, cfg);
            return r;
        } catch (Throwable t) {
            return "失败：" + t.getMessage();
        }
    }

    public static List<String> diagnostics() {
        List<String> lines = new ArrayList<String>();
        lines.add("sdk=" + (sdk != null));
        lines.add("ready=" + ready);
        lines.add("text工厂=" + (mTextFactory == null ? "缺" : mTextFactory.getName()));
        lines.add("监听器=" + (listenerCls == null ? "缺" : "ok"));
        return lines;
    }
}
