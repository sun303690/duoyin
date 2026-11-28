package com.secret.dyhide.ai;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/**
 * 模型配置集合。序列化格式刻意与 DouAi 的 ai_model_settings_v2 一致：
 * {"version":2,"activeId":"...","configs":[...]}
 * 多两个本模块自用的字段：replyModelId / commentModelId（自动回复、评论区各自绑定模型）。
 */
public final class AiModels {

    public static final int MAX = 50;

    public final List<AiModelConfig> configs;
    public final String activeId;
    public final String replyModelId;
    public final String commentModelId;

    public AiModels(List<AiModelConfig> configs, String activeId, String replyModelId,
            String commentModelId) {
        if (configs.size() > MAX) throw new IllegalArgumentException("模型配置最多 " + MAX + " 项");
        HashSet<String> ids = new HashSet<String>();
        for (AiModelConfig c : configs) {
            if (c.id.isEmpty() || !ids.add(c.id)) throw new IllegalArgumentException("配置标识重复或为空");
        }
        this.configs = Collections.unmodifiableList(new ArrayList<AiModelConfig>(configs));
        this.activeId = pick(activeId, ids);
        this.replyModelId = pick(replyModelId, ids);
        this.commentModelId = pick(commentModelId, ids);
    }

    private static String pick(String id, HashSet<String> ids) {
        String v = id == null ? "" : id.trim();
        return ids.contains(v) ? v : "";
    }

    public static AiModels empty() {
        return new AiModels(Collections.<AiModelConfig>emptyList(), "", "", "");
    }

    public static AiModels parse(String serialized) {
        if (serialized == null || serialized.trim().isEmpty()) return empty();
        try {
            JSONObject root = new JSONObject(serialized);
            int version = root.optInt("version", 2);
            if (version != 2) throw new IllegalArgumentException("模型配置版本不支持: " + version);
            JSONArray entries = root.optJSONArray("configs");
            List<AiModelConfig> list = new ArrayList<AiModelConfig>();
            if (entries != null) {
                for (int i = 0; i < entries.length(); i++) {
                    list.add(AiModelConfig.fromJson(entries.optJSONObject(i)));
                }
            }
            return new AiModels(list, root.optString("activeId", ""),
                    root.optString("replyModelId", ""), root.optString("commentModelId", ""));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("模型配置无法读取", e);
        }
    }

    public String serialize() {
        try {
            JSONArray entries = new JSONArray();
            for (AiModelConfig c : configs) entries.put(c.toJson());
            return new JSONObject().put("version", 2).put("activeId", activeId)
                    .put("replyModelId", replyModelId).put("commentModelId", commentModelId)
                    .put("configs", entries).toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public AiModelConfig byId(String id) {
        for (AiModelConfig c : configs) if (c.id.equals(id)) return c;
        return null;
    }

    /** 自动回复/自动评论各自绑定的模型；没绑就回落 activeId。 */
    public AiModelConfig forKind(String kind) {
        String id = KIND_REPLY.equals(kind) ? replyModelId : commentModelId;
        AiModelConfig c = id.isEmpty() ? null : byId(id);
        if (c == null && !activeId.isEmpty()) c = byId(activeId);
        return c;
    }

    public static final String KIND_REPLY = "reply";
    public static final String KIND_COMMENT = "comment";

    public String boundId(String kind) {
        return KIND_REPLY.equals(kind) ? replyModelId : commentModelId;
    }

    public AiModels withBinding(String kind, String modelId) {
        return new AiModels(configs, activeId,
                KIND_REPLY.equals(kind) ? modelId : replyModelId,
                KIND_COMMENT.equals(kind) ? modelId : commentModelId);
    }

    public AiModels upsert(AiModelConfig config, boolean activate) {
        config.validate(false);
        List<AiModelConfig> next = new ArrayList<AiModelConfig>();
        boolean replaced = false;
        for (AiModelConfig existing : configs) {
            if (existing.id.equals(config.id)) {
                next.add(config);
                replaced = true;
            } else {
                next.add(existing);
            }
        }
        if (!replaced) next.add(config);
        return new AiModels(next, activate ? config.id : activeId, replyModelId, commentModelId);
    }

    public AiModels remove(String id) {
        List<AiModelConfig> next = new ArrayList<AiModelConfig>();
        for (AiModelConfig c : configs) if (!c.id.equals(id)) next.add(c);
        return new AiModels(next, activeId.equals(id) ? "" : activeId,
                replyModelId.equals(id) ? "" : replyModelId,
                commentModelId.equals(id) ? "" : commentModelId);
    }

    public AiModels activate(String id) {
        return new AiModels(configs, id, replyModelId, commentModelId);
    }
}
