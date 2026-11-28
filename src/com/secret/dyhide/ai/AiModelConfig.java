package com.secret.dyhide.ai;

import org.json.JSONObject;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一个自包含的模型配置。JSON 结构与 DouAi 的 ai_model_settings_v2 兼容，便于直接导入。
 * 只保留本模块要用的字段：协议、端点、Key、模型名、系统提示词、上下文轮数、采样参数。
 */
public final class AiModelConfig {

    public static final String CHAT = "chat_completions";
    public static final String RESPONSES = "responses";
    public static final String ANTHROPIC = "anthropic";
    public static final String GEMINI = "gemini";

    public static final String[] PROTOCOLS = {CHAT, RESPONSES, ANTHROPIC, GEMINI};
    public static final String[] PROTOCOL_LABELS = {
            "OpenAI Chat", "OpenAI Responses", "Claude Messages", "Gemini"};

    public final String id;
    public final String name;
    public final String protocol;
    public final String apiEndpoint;
    public final String apiKey;
    public final String modelName;
    /** 模型列表地址（可选）。DouAi 同名字段；留空则用 <接口地址>/models。 */
    public final String modelsEndpoint;
    public final String systemPrompt;
    public final int contextRounds;
    public final int timeoutSeconds;
    public final boolean temperatureEnabled;
    public final double temperature;
    public final boolean maxTokensEnabled;
    public final int maxTokens;
    public final boolean topPEnabled;
    public final double topP;
    public final String customHeaders;
    public final String customParameters;

    private AiModelConfig(JSONObject json) {
        id = json.optString("id", "").trim();
        name = json.optString("name", "").trim();
        protocol = json.optString("protocol", CHAT).trim();
        apiEndpoint = json.optString("apiEndpoint", "").trim();
        apiKey = json.optString("apiKey", "").trim();
        modelName = json.optString("modelName", "").trim();
        modelsEndpoint = json.optString("modelsEndpoint", "").trim();
        systemPrompt = json.optString("systemPrompt", "");
        contextRounds = json.optInt("contextRounds", 6);
        timeoutSeconds = json.optInt("timeoutSeconds", 40);
        temperatureEnabled = json.optBoolean("temperatureEnabled", false);
        temperature = json.optDouble("temperature", 0.7);
        maxTokensEnabled = json.optBoolean("maxTokensEnabled", false);
        maxTokens = json.optInt("maxTokens", 512);
        topPEnabled = json.optBoolean("topPEnabled", false);
        topP = json.optDouble("topP", 1.0);
        customHeaders = json.optString("customHeaders", "{}").trim();
        customParameters = json.optString("customParameters", "{}").trim();
    }

    public static AiModelConfig fromJson(JSONObject json) {
        if (json == null) throw new IllegalArgumentException("模型配置为空");
        return new AiModelConfig(json);
    }

    /** 面板里拼一行新配置用。 */
    public static AiModelConfig of(String id, String name, String protocol, String endpoint,
            String key, String model, String prompt) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id).put("name", name).put("protocol", protocol)
                    .put("apiEndpoint", endpoint).put("apiKey", key)
                    .put("modelName", model).put("systemPrompt", prompt)
                    .put("modelsEndpoint", "");
        } catch (Exception ignored) {
        }
        return new AiModelConfig(o);
    }

    public JSONObject toJson() {
        try {
            return new JSONObject().put("id", id).put("name", name).put("protocol", protocol)
                    .put("apiEndpoint", apiEndpoint).put("apiKey", apiKey)
                    .put("modelName", modelName).put("systemPrompt", systemPrompt)
                    .put("modelsEndpoint", modelsEndpoint)
                    .put("contextRounds", contextRounds).put("timeoutSeconds", timeoutSeconds)
                    .put("temperatureEnabled", temperatureEnabled).put("temperature", temperature)
                    .put("maxTokensEnabled", maxTokensEnabled).put("maxTokens", maxTokens)
                    .put("topPEnabled", topPEnabled).put("topP", topP)
                    .put("customHeaders", customHeaders).put("customParameters", customParameters);
        } catch (Exception e) {
            throw new IllegalStateException("模型配置无法序列化", e);
        }
    }

    public void validate(boolean requireModel) {
        if (id.isEmpty() || id.length() > 128) throw new IllegalArgumentException("配置标识无效");
        if (name.isEmpty() || name.length() > 80) throw new IllegalArgumentException("名称需要 1~80 字");
        boolean ok = false;
        for (String p : PROTOCOLS) ok |= p.equals(protocol);
        if (!ok) throw new IllegalArgumentException("接口协议无效");
        if (apiEndpoint.isEmpty()) throw new IllegalArgumentException("接口地址为空");
        if (!apiEndpoint.startsWith("https://") && !apiEndpoint.startsWith("http://")) {
            throw new IllegalArgumentException("接口地址必须以 http(s):// 开头");
        }
        if (requireModel && modelName.isEmpty()) throw new IllegalArgumentException("模型名为空");
        if (contextRounds < 0 || contextRounds > 50) throw new IllegalArgumentException("上下文轮数 0~50");
        if (timeoutSeconds < 3 || timeoutSeconds > 300) throw new IllegalArgumentException("超时 3~300 秒");
        headers();
        parameters();
    }

    public Map<String, String> headers() {
        JSONObject o = parseObject(customHeaders, "自定义请求头");
        LinkedHashMap<String, String> out = new LinkedHashMap<String, String>();
        Iterator<String> keys = o.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            String v = o.optString(k, "");
            if (!k.isEmpty()) out.put(k, v);
        }
        return Collections.unmodifiableMap(out);
    }

    public JSONObject parameters() {
        return parseObject(customParameters, "自定义参数");
    }

    private static JSONObject parseObject(String raw, String label) {
        if (raw == null || raw.trim().isEmpty()) return new JSONObject();
        try {
            JSONObject o = new JSONObject(raw);
            return o;
        } catch (Exception e) {
            throw new IllegalArgumentException(label + " 必须是 JSON 对象");
        }
    }

    public String describe() {
        return name + " · " + labelOf(protocol) + " · " + modelName;
    }

    public static String labelOf(String protocol) {
        for (int i = 0; i < PROTOCOLS.length; i++) {
            if (PROTOCOLS[i].equals(protocol)) return PROTOCOL_LABELS[i];
        }
        return protocol;
    }
}
