package com.secret.dyhide.ai;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 自动回复/自动评论的开关与节流。整份存进 ai.json 的 auto 节点。
 * 只用能解释清楚、用户看得懂的字段；不做「智能打分」之类黑箱。
 */
public final class AutoReplySettings {

    public static final String DEFAULT_COMMENT_PROMPT =
            "你在刷短视频。根据视频标题和作者写一条真实的评论：20 字以内、口语化、"
                    + "就事论事、可以带一点情绪，不要提 AI，不要复读标题，不要用「沙发」「第一」这类灌水词。只输出评论本身。";

    /** 总开关：私信自动回复。 */
    public final boolean replyEnabled;
    /** 评论区：在别人视频下发新评论。 */
    public final boolean commentEnabled;
    /** 只回文本消息（图片/表情/语音不回）。 */
    public final boolean textOnly;
    /** 首次回复前的最小/最大随机延迟（秒）。 */
    public final int minDelaySeconds;
    public final int maxDelaySeconds;
    /** 同一联系人两条自动回复之间的冷却（分钟）。 */
    public final int cooldownMinutes;
    /** 每天每个联系人自动回复上限，0 = 不限。 */
    public final int dailyPerContact;
    /** 每天全局上限，0 = 不限。 */
    public final int dailyTotal;
    /** 触发关键词，空 = 不限制。 */
    public final List<String> keywords;
    /** 免打扰名单（按昵称精确匹配，命中不回）。 */
    public final List<String> mutedNames;
    /** 人设/系统提示词，覆盖模型自带。 */
    public final String systemPrompt;
    /** 生成评论用的提示词。 */
    public final String commentPrompt;
    /** 自动评论每天上限，0 = 不限。 */
    public final int commentDaily;
    /** 自动评论下单条延迟（秒），避免选中就发。 */
    public final int commentDelaySeconds;
    /** 同一作者的评论冷却（分钟）。 */
    public final int commentAuthorCooldown;

    public AutoReplySettings(boolean replyEnabled, boolean commentEnabled, boolean textOnly,
            int minDelaySeconds, int maxDelaySeconds, int cooldownMinutes, int dailyPerContact,
            int dailyTotal, List<String> keywords, List<String> mutedNames, String systemPrompt,
            String commentPrompt, int commentDaily, int commentDelaySeconds, int commentAuthorCooldown) {
        this.replyEnabled = replyEnabled;
        this.commentEnabled = commentEnabled;
        this.textOnly = textOnly;
        this.minDelaySeconds = clamp(minDelaySeconds, 0, 600);
        this.maxDelaySeconds = clamp(Math.max(maxDelaySeconds, minDelaySeconds), 0, 600);
        this.cooldownMinutes = clamp(cooldownMinutes, 0, 1440);
        this.dailyPerContact = clamp(dailyPerContact, 0, 200);
        this.dailyTotal = clamp(dailyTotal, 0, 1000);
        this.keywords = Collections.unmodifiableList(new ArrayList<String>(keywords));
        this.mutedNames = Collections.unmodifiableList(new ArrayList<String>(mutedNames));
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
        this.commentPrompt = commentPrompt == null || commentPrompt.trim().isEmpty()
                ? DEFAULT_COMMENT_PROMPT : commentPrompt;
        this.commentDaily = clamp(commentDaily, 0, 500);
        this.commentDelaySeconds = clamp(commentDelaySeconds, 0, 600);
        this.commentAuthorCooldown = clamp(commentAuthorCooldown, 0, 1440);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static AutoReplySettings defaults() {
        return new AutoReplySettings(false, false, true, 3, 8, 10, 20, 200,
                Collections.<String>emptyList(), Collections.<String>emptyList(), "",
                DEFAULT_COMMENT_PROMPT, 20, 8, 30);
    }

    public static AutoReplySettings parse(JSONObject o) {
        if (o == null) return defaults();
        return new AutoReplySettings(
                o.optBoolean("replyEnabled", false),
                o.optBoolean("commentEnabled", false),
                o.optBoolean("textOnly", true),
                o.optInt("minDelaySeconds", 3),
                o.optInt("maxDelaySeconds", 8),
                o.optInt("cooldownMinutes", 10),
                o.optInt("dailyPerContact", 20),
                o.optInt("dailyTotal", 200),
                list(o.optJSONArray("keywords")),
                list(o.optJSONArray("mutedNames")),
                o.optString("systemPrompt", ""),
                o.optString("commentPrompt", DEFAULT_COMMENT_PROMPT),
                o.optInt("commentDaily", 20),
                o.optInt("commentDelaySeconds", 2),
                o.optInt("commentAuthorCooldown", 30));
    }

    private static List<String> list(JSONArray a) {
        if (a == null) return Collections.emptyList();
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < a.length(); i++) {
            String s = a.optString(i, "").trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("replyEnabled", replyEnabled).put("commentEnabled", commentEnabled)
                    .put("textOnly", textOnly).put("minDelaySeconds", minDelaySeconds)
                    .put("maxDelaySeconds", maxDelaySeconds).put("cooldownMinutes", cooldownMinutes)
                    .put("dailyPerContact", dailyPerContact).put("dailyTotal", dailyTotal)
                    .put("keywords", new JSONArray(keywords)).put("mutedNames", new JSONArray(mutedNames))
                    .put("systemPrompt", systemPrompt)
                    .put("commentPrompt", commentPrompt).put("commentDaily", commentDaily)
                    .put("commentDelaySeconds", commentDelaySeconds)
                    .put("commentAuthorCooldown", commentAuthorCooldown);
        } catch (Exception ignored) {
        }
        return o;
    }

    private AutoReplySettings copy(boolean reply, boolean comment, boolean onlyText, String prompt,
            String cPrompt, int cDaily, int cDelay, int cCool) {
        return new AutoReplySettings(reply, comment, onlyText, minDelaySeconds, maxDelaySeconds,
                cooldownMinutes, dailyPerContact, dailyTotal, keywords, mutedNames, prompt,
                cPrompt, cDaily, cDelay, cCool);
    }

    public AutoReplySettings withReply(boolean v) {
        return copy(v, commentEnabled, textOnly, systemPrompt, commentPrompt, commentDaily,
                commentDelaySeconds, commentAuthorCooldown);
    }

    public AutoReplySettings withComment(boolean v) {
        return copy(replyEnabled, v, textOnly, systemPrompt, commentPrompt, commentDaily,
                commentDelaySeconds, commentAuthorCooldown);
    }

    public AutoReplySettings withTextOnly(boolean v) {
        return copy(replyEnabled, commentEnabled, v, systemPrompt, commentPrompt, commentDaily,
                commentDelaySeconds, commentAuthorCooldown);
    }

    public AutoReplySettings withPrompt(String v) {
        return copy(replyEnabled, commentEnabled, textOnly, v, commentPrompt, commentDaily,
                commentDelaySeconds, commentAuthorCooldown);
    }

    public AutoReplySettings withLimits(int minDelay, int maxDelay, int cooldown, int perContact,
            int total) {
        return new AutoReplySettings(replyEnabled, commentEnabled, textOnly, minDelay, maxDelay,
                cooldown, perContact, total, keywords, mutedNames, systemPrompt, commentPrompt,
                commentDaily, commentDelaySeconds, commentAuthorCooldown);
    }

    public AutoReplySettings withCommentPrompt(String v) {
        return copy(replyEnabled, commentEnabled, textOnly, systemPrompt, v, commentDaily,
                commentDelaySeconds, commentAuthorCooldown);
    }

    public AutoReplySettings withCommentLimits(int daily, int delay, int authorCooldown) {
        return copy(replyEnabled, commentEnabled, textOnly, systemPrompt, commentPrompt, daily,
                delay, authorCooldown);
    }

    /** 关键词为空时一律放行；否则原文需包含任一关键词。 */
    public boolean matches(String text) {
        if (keywords.isEmpty()) return true;
        if (text == null) return false;
        String lower = text.toLowerCase();
        for (String k : keywords) {
            if (lower.contains(k.toLowerCase())) return true;
        }
        return false;
    }

    public boolean muted(String name) {
        if (name == null || name.trim().isEmpty()) return false;
        String trimmed = name.trim();
        for (String n : mutedNames) {
            if (n.equals(trimmed) || trimmed.contains(n)) return true;
        }
        return false;
    }
}
