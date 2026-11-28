package com.secret.dyhide.ai;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.secret.dyhide.bridge.Xp;

/**
 * 模型调用：从 DouAi 的 ChatCompletionClient 里裁出「非流式对话」这一条线，
 * 保留四种协议（OpenAI Chat / OpenAI Responses / Claude Messages / Gemini）的请求构造与响应解析。
 * 流式、图片、联网检索、结构化分析不在这里——自动回复用不上。
 */
public final class ChatClient {

    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;
    public static final int MAX_REPLY_CHARS = 1000;

    /** 一轮历史，只留文本。 */
    private static final class Turn {
        final String prompt;
        final String answer;

        Turn(String prompt, String answer) {
            this.prompt = prompt;
            this.answer = answer;
        }
    }

    private final Map<String, ArrayDeque<Turn>> history =
            new LinkedHashMap<String, ArrayDeque<Turn>>();
    private final Object lock = new Object();

    public void clearHistory() {
        synchronized (lock) {
            history.clear();
        }
    }

    public void forget(String conversation) {
        synchronized (lock) {
            history.remove(conversation);
        }
    }

    /** 阻塞调用，必须在后台线程跑。 */
    public String reply(String conversation, String prompt, AiModelConfig cfg) throws Exception {
        return reply(conversation, prompt, cfg, null);
    }

    /**
     * @param overrideSystem 非空则覆盖模型自带提示词（自动回复按「人设+场景」动态拼）
     */
    public String reply(String conversation, String prompt, AiModelConfig cfg,
            String overrideSystem) throws Exception {
        if (cfg == null) throw new IllegalStateException("未配置模型");
        cfg.validate(true);
        if (prompt == null || prompt.trim().isEmpty()) throw new IllegalArgumentException("消息为空");
        if (prompt.length() > 4000) throw new IllegalArgumentException("消息超过 4000 字");

        String system = overrideSystem == null ? cfg.systemPrompt : overrideSystem;
        List<Turn> prior;
        String key = conversation == null ? "" : conversation;
        synchronized (lock) {
            ArrayDeque<Turn> q = history.get(key);
            if (q != null) {
                while (q.size() > cfg.contextRounds) q.pollFirst();
                prior = new ArrayList<Turn>(q);
            } else {
                prior = Collections.emptyList();
            }
        }

        String url = requestEndpoint(cfg, cfg.modelName);
        JSONObject body = requestBody(cfg, prior, prompt, system);
        String raw = post(url, body, cfg);
        final String protocol = cfg.protocol;
        String result;
        try {
            validateCompleted(protocol, raw);
            result = parseReply(protocol, raw);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("响应格式无法解析: " + e.getClass().getSimpleName());
        }
        if (result == null || result.isEmpty()) throw new IllegalStateException("模型返回为空");
        if (result.length() > MAX_REPLY_CHARS) result = result.substring(0, MAX_REPLY_CHARS);

        synchronized (lock) {
            if (cfg.contextRounds > 0) {
                ArrayDeque<Turn> q = history.get(key);
                if (q == null) {
                    q = new ArrayDeque<Turn>();
                    history.put(key, q);
                }
                q.addLast(new Turn(prompt, result));
                while (q.size() > cfg.contextRounds) q.pollFirst();
            }
        }
        return result;
    }

    // ---------------- 传输 ----------------

    private static String post(String url, JSONObject body, AiModelConfig cfg) throws Exception {
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            int timeout = cfg.timeoutSeconds * 1000;
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            authenticate(c, cfg);
            c.setFixedLengthStreamingMode(payload.length);
            OutputStream out = c.getOutputStream();
            try {
                out.write(payload);
            } finally {
                out.close();
            }
            int status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = in == null ? "" : readBounded(in, MAX_RESPONSE_BYTES);
            if (status < 200 || status >= 300) {
                throw new IllegalStateException(explain(status, text, url, cfg));
            }
            return text;
        } finally {
            try {
                c.disconnect();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void authenticate(HttpURLConnection c, AiModelConfig cfg) {
        for (Map.Entry<String, String> e : cfg.headers().entrySet()) {
            c.setRequestProperty(e.getKey(), e.getValue());
        }
        if (cfg.apiKey.isEmpty()) return;
        if (AiModelConfig.ANTHROPIC.equals(cfg.protocol)) {
            c.setRequestProperty("x-api-key", cfg.apiKey);
            c.setRequestProperty("anthropic-version", "2023-06-01");
        } else if (AiModelConfig.GEMINI.equals(cfg.protocol)) {
            c.setRequestProperty("x-goog-api-key", cfg.apiKey);
        } else {
            c.setRequestProperty("Authorization", "Bearer " + cfg.apiKey);
        }
    }

    /** 用户常把完整路径粘进「接口地址」，这里统一剥到 base，避免拼出 /v1/chat/completions/models。 */
    static String baseUrl(String raw) {
        String base = raw == null ? "" : raw.trim().replaceAll("/+$", "");
        String[] tails = {"/chat/completions", "/responses", "/completions", "/messages",
                "/embeddings", "/images/generations"};
        for (String tail : tails) {
            if (base.endsWith(tail)) {
                base = base.substring(0, base.length() - tail.length());
                break;
            }
        }
        base = base.replaceAll("/models/[^/]+:(stream)?generateContent(\\?[^/]*)?$", "");
        return base.replaceAll("/+$", "");
    }

    public static String requestEndpoint(AiModelConfig cfg, String model) {
        String base = baseUrl(cfg.apiEndpoint);
        if (AiModelConfig.CHAT.equals(cfg.protocol)) return base + "/chat/completions";
        if (AiModelConfig.RESPONSES.equals(cfg.protocol)) return base + "/responses";
        if (AiModelConfig.ANTHROPIC.equals(cfg.protocol)) return base + "/messages";
        if (AiModelConfig.GEMINI.equals(cfg.protocol)) {
            String clean = base.replaceAll("/models/[^/]+:(stream|)generateContent(\\?alt=sse)?$", "");
            return clean + "/models/" + encode(model) + ":generateContent";
        }
        throw new IllegalArgumentException("不支持的接口协议");
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    // ---------------- 请求体 ----------------

    private static JSONObject requestBody(AiModelConfig cfg, List<Turn> prior, String prompt,
            String system) throws Exception {
        JSONObject body = new JSONObject().put("model", cfg.modelName);
        JSONObject params = cfg.parameters();
        java.util.Iterator<String> keys = params.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            body.put(k, params.get(k));
        }
        String protocol = cfg.protocol;
        if (AiModelConfig.CHAT.equals(protocol)) {
            JSONArray messages = new JSONArray();
            if (system != null && !system.isEmpty()) {
                messages.put(new JSONObject().put("role", "system").put("content", system));
            }
            appendHistory(messages, prior, protocol);
            messages.put(new JSONObject().put("role", "user").put("content", prompt));
            body.put("messages", messages).put("stream", false);
            if (cfg.temperatureEnabled) body.put("temperature", cfg.temperature);
            if (cfg.topPEnabled) body.put("top_p", cfg.topP);
            if (cfg.maxTokensEnabled) body.put("max_tokens", cfg.maxTokens);
        } else if (AiModelConfig.RESPONSES.equals(protocol)) {
            JSONArray input = new JSONArray();
            appendHistory(input, prior, protocol);
            input.put(new JSONObject().put("role", "user").put("content", prompt));
            body.put("input", input).put("stream", false).put("store", false);
            if (system != null && !system.isEmpty()) body.put("instructions", system);
            if (cfg.temperatureEnabled) body.put("temperature", cfg.temperature);
            if (cfg.topPEnabled) body.put("top_p", cfg.topP);
            if (cfg.maxTokensEnabled) body.put("max_output_tokens", cfg.maxTokens);
        } else if (AiModelConfig.ANTHROPIC.equals(protocol)) {
            JSONArray messages = new JSONArray();
            appendHistory(messages, prior, protocol);
            messages.put(new JSONObject().put("role", "user").put("content", prompt));
            body.put("messages", messages)
                    .put("max_tokens", cfg.maxTokensEnabled ? cfg.maxTokens : 512)
                    .put("stream", false);
            if (system != null && !system.isEmpty()) body.put("system", system);
            if (cfg.temperatureEnabled) body.put("temperature", cfg.temperature);
            if (cfg.topPEnabled) body.put("top_p", cfg.topP);
        } else if (AiModelConfig.GEMINI.equals(protocol)) {
            JSONArray contents = new JSONArray();
            appendHistory(contents, prior, protocol);
            contents.put(new JSONObject().put("role", "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", prompt))));
            body.remove("model");
            body.put("contents", contents);
            if (system != null && !system.isEmpty()) {
                body.put("systemInstruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", system))));
            }
            JSONObject generation = body.optJSONObject("generationConfig");
            if (generation == null) generation = new JSONObject();
            if (cfg.temperatureEnabled) generation.put("temperature", cfg.temperature);
            if (cfg.topPEnabled) generation.put("topP", cfg.topP);
            if (cfg.maxTokensEnabled) generation.put("maxOutputTokens", cfg.maxTokens);
            if (generation.length() > 0) body.put("generationConfig", generation);
        } else {
            throw new IllegalArgumentException("不支持的接口协议");
        }
        return body;
    }

    private static void appendHistory(JSONArray target, List<Turn> prior, String protocol)
            throws Exception {
        for (Turn turn : prior) {
            if (AiModelConfig.GEMINI.equals(protocol)) {
                target.put(new JSONObject().put("role", "user")
                        .put("parts", new JSONArray().put(new JSONObject().put("text", turn.prompt))));
                target.put(new JSONObject().put("role", "model")
                        .put("parts", new JSONArray().put(new JSONObject().put("text", turn.answer))));
            } else {
                target.put(new JSONObject().put("role", "user").put("content", turn.prompt));
                target.put(new JSONObject().put("role", "assistant").put("content", turn.answer));
            }
        }
    }

    // ---------------- 响应 ----------------

    private static String parseReply(String protocol, String json) throws Exception {
        JSONObject r = new JSONObject(json);
        if (AiModelConfig.CHAT.equals(protocol)) {
            return r.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content").trim();
        }
        if (AiModelConfig.RESPONSES.equals(protocol)) {
            String direct = r.optString("output_text", "").trim();
            if (!direct.isEmpty()) return direct;
            StringBuilder sb = new StringBuilder();
            JSONArray items = r.optJSONArray("output");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    JSONArray blocks = item == null ? null : item.optJSONArray("content");
                    if (blocks == null) continue;
                    for (int j = 0; j < blocks.length(); j++) {
                        JSONObject b = blocks.optJSONObject(j);
                        if (b != null && ("output_text".equals(b.optString("type"))
                                || "text".equals(b.optString("type")))) {
                            sb.append(b.optString("text"));
                        }
                    }
                }
            }
            return sb.toString().trim();
        }
        if (AiModelConfig.ANTHROPIC.equals(protocol)) {
            JSONArray content = r.getJSONArray("content");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < content.length(); i++) {
                JSONObject b = content.optJSONObject(i);
                if (b != null && "text".equals(b.optString("type"))) sb.append(b.optString("text"));
            }
            return sb.toString().trim();
        }
        if (AiModelConfig.GEMINI.equals(protocol)) {
            JSONArray parts = r.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.optJSONObject(i);
                if (p != null && !p.optBoolean("thought", false)
                        && p.opt("text") instanceof String) {
                    sb.append(p.getString("text"));
                }
            }
            return sb.toString().trim();
        }
        throw new IllegalArgumentException("不支持的接口协议");
    }

    /** 被拒答/截断的响应不能当成正常回复发出去。 */
    private static void validateCompleted(String protocol, String json) throws Exception {
        JSONObject r = new JSONObject(json);
        if (r.has("error") && !r.isNull("error")) {
            throw new IllegalStateException("接口返回错误: " + brief(r.opt("error")));
        }
        boolean incomplete = false;
        if (AiModelConfig.RESPONSES.equals(protocol)) {
            incomplete = r.has("status") && !"completed".equals(r.opt("status"));
        } else if (AiModelConfig.CHAT.equals(protocol)) {
            JSONObject choice = r.getJSONArray("choices").getJSONObject(0);
            incomplete = choice.has("finish_reason") && !"stop".equals(choice.opt("finish_reason"));
        } else if (AiModelConfig.ANTHROPIC.equals(protocol)) {
            String reason = r.optString("stop_reason", "");
            incomplete = !reason.isEmpty() && !"end_turn".equals(reason)
                    && !"stop_sequence".equals(reason);
        } else if (AiModelConfig.GEMINI.equals(protocol)) {
            JSONObject feedback = r.optJSONObject("promptFeedback");
            incomplete = feedback != null && feedback.has("blockReason")
                    && !feedback.isNull("blockReason");
            JSONObject candidate = r.getJSONArray("candidates").getJSONObject(0);
            String reason = candidate.optString("finishReason", "");
            incomplete |= !reason.isEmpty() && !"STOP".equals(reason);
        }
        if (incomplete) throw new IllegalStateException("回复被截断或被拒绝（finish_reason 非正常结束）");
    }

    private static String brief(Object value) {
        String s = String.valueOf(value).replace('\n', ' ');
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    public static String readBounded(InputStream in, int maximumBytes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int read;
        try {
            while ((read = in.read(buf)) != -1) {
                if (out.size() + read > maximumBytes) throw new IllegalStateException("响应超过上限");
                out.write(buf, 0, read);
            }
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }

    /** 拉模型列表（面板「刷新模型」按钮用）。 */
    public static List<String> fetchModels(AiModelConfig cfg) throws Exception {
        String list = cfg.modelsEndpoint == null ? "" : cfg.modelsEndpoint.trim();
        String url = (list.startsWith("http://") || list.startsWith("https://"))
                ? list : baseUrl(cfg.apiEndpoint) + "/models";
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            int timeout = Math.max(10, cfg.timeoutSeconds / 2) * 1000;
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setRequestMethod("GET");
            authenticate(c, cfg);
            int status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = in == null ? "" : readBounded(in, MAX_RESPONSE_BYTES);
            if (status < 200 || status >= 300) throw new IllegalStateException(explain(status, text, url, cfg));
            JSONObject root = new JSONObject(text);
            JSONArray items = AiModelConfig.GEMINI.equals(cfg.protocol)
                    ? root.optJSONArray("models") : root.optJSONArray("data");
            if (items == null) items = root.optJSONArray("models");
            if (items == null) throw new IllegalStateException("模型列表格式无法识别");
            List<String> ids = new ArrayList<String>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id", item.optString("name", ""));
                if (id.startsWith("models/")) id = id.substring(7);
                if (!id.isEmpty() && !ids.contains(id)) ids.add(id);
            }
            Collections.sort(ids);
            return ids;
        } finally {
            try {
                c.disconnect();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 面板要能一眼看出是「没带 Key」「路径不对」还是「模型被禁」。 */
    static String explain(int status, String body, String url, AiModelConfig cfg) {
        StringBuilder sb = new StringBuilder("HTTP ").append(status);
        if (status == 401 || status == 403) {
            sb.append(" 鉴权失败：").append(cfg.apiKey.isEmpty() ? "API Key 是空的" : "Key 无效或无权限");
        } else if (status == 404) {
            sb.append(" 路径不存在");
        }
        String clean = body == null ? "" : body.replace('\n', ' ').replace('\r', ' ').trim();
        if (clean.length() > 300) clean = clean.substring(0, 300) + "…";
        if (!clean.isEmpty()) sb.append("\n").append(clean);
        sb.append("\n").append(url);
        sb.append("\nKey=").append(cfg.apiKey.isEmpty() ? "空" : "已填(" + cfg.apiKey.length() + " 字符)");
        return sb.toString();
    }

    static void log(String msg) {
        Xp.log("[ai] " + msg);
    }
}
