package com.secret.dyhide.ai;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import com.secret.dyhide.uikit.Cell;
import com.secret.dyhide.uikit.Dialogs;
import com.secret.dyhide.uikit.Palette;
import com.secret.dyhide.uikit.Sheet;
import com.secret.dyhide.uikit.Toggle;
import com.secret.dyhide.uikit.Ui;

/**
 * 面板里的「AI」区块：模型配置、自动回复开关、节流、人设、自检。
 * 全部在宿主进程里跑，直接读写 dyhide/ai.json。
 */
public final class AiPanel {

    private AiPanel() {
    }

    public static LinearLayout card(final Context ctx, final Palette p) {
        final LinearLayout g = Cell.group(ctx, p);
        final AutoReplySettings auto = AiStore.auto(ctx);

        try { seedPreset(ctx); } catch (Throwable ignored) { }
        final TextView modelSub = Cell.value(ctx, p, modelSummary(AiStore.models(ctx)));
        Cell.addRow(g, Cell.row(ctx, p, "AI 模型", "协议 / 地址 / Key / 模型名", modelSub, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        modelList(ctx, p, new Runnable() {
                            @Override public void run() {
                                modelSub.setText(modelSummary(AiStore.models(ctx)));
                            }
                        });
                    }
                }), p);

        Cell.addRow(g, Cell.switchRow(ctx, p, "私信自动回复", "对方发来文本消息时用模型回复",
                auto.replyEnabled, new Toggle.OnChange() {
                    @Override public void onChange(Toggle t, boolean checked) {
                        AiStore.saveAuto(ctx, AiStore.auto(ctx).withReply(checked));
                        Toast.makeText(ctx, checked ? "已开启（首次需先打开一次消息页拿到 IM 上下文）"
                                : "已关闭", Toast.LENGTH_SHORT).show();
                    }
                }), p);

        Cell.addRow(g, Cell.switchRow(ctx, p, "自动评论（别人视频）", "刷到视频时用模型发一条评论",
                auto.commentEnabled, new Toggle.OnChange() {
                    @Override public void onChange(Toggle t, boolean checked) {
                        AiStore.saveAuto(ctx, AiStore.auto(ctx).withComment(checked));
                        Toast.makeText(ctx, checked ? "已开启：选中视频 " + auto.commentDelaySeconds
                                + " 秒后生成评论" : "已关闭", Toast.LENGTH_SHORT).show();
                    }
                }), p);

        Cell.addRow(g, Cell.switchRow(ctx, p, "只评论我关注的作者", "关注状态未知时一律不发",
                AiStore.flag(ctx, "onlyFollowedComment", true), new Toggle.OnChange() {
                    @Override public void onChange(Toggle t, boolean checked) {
                        AiStore.setFlag(ctx, "onlyFollowedComment", checked);
                    }
                }), p);

        Cell.addRow(g, Cell.switchRow(ctx, p, "只回复我关注的人", "私信侧同一条规则",
                AiStore.flag(ctx, "onlyFollowedReply", true), new Toggle.OnChange() {
                    @Override public void onChange(Toggle t, boolean checked) {
                        AiStore.setFlag(ctx, "onlyFollowedReply", checked);
                    }
                }), p);

        Cell.addRow(g, Cell.row(ctx, p, "评论生成提示词", "决定评论语气与人设",
                Cell.value(ctx, p, auto.commentPrompt.length() + " 字"), true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Dialogs.input(ctx, "评论生成提示词", "20 字以内、口语化、别提 AI",
                                AiStore.auto(ctx).commentPrompt, false, new Dialogs.Callback() {
                                    @Override public void run(String s) {
                                        AiStore.saveAuto(ctx, AiStore.auto(ctx).withCommentPrompt(s));
                                        Toast.makeText(ctx, "已保存", Toast.LENGTH_SHORT).show();
                                    }
                                });
                    }
                }), p);

        Cell.addRow(g, Cell.row(ctx, p, "评论节流", "每日上限 / 延迟 / 作者冷却",
                Cell.value(ctx, p, (auto.commentDaily == 0 ? "不限" : auto.commentDaily + "/天")
                        + " · " + auto.commentDelaySeconds + "s · " + auto.commentAuthorCooldown + "m"),
                true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        commentLimits(ctx);
                    }
                }), p);

        Cell.addRow(g, Cell.row(ctx, p, "人设提示词", "留空则用模型自带的系统提示词",
                Cell.value(ctx, p, auto.systemPrompt.isEmpty() ? "未设置"
                        : auto.systemPrompt.length() + " 字"), true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Dialogs.input(ctx, "人设提示词", "例如：回复要短、口语化，别暴露你是 AI",
                                AiStore.auto(ctx).systemPrompt, false, new Dialogs.Callback() {
                                    @Override public void run(String s) {
                                        AiStore.saveAuto(ctx, AiStore.auto(ctx).withPrompt(s));
                                        Toast.makeText(ctx, "已保存", Toast.LENGTH_SHORT).show();
                                    }
                                });
                    }
                }), p);

        Cell.addRow(g, Cell.row(ctx, p, "节流与上限", "延迟 / 冷却 / 每日条数",
                Cell.value(ctx, p, throttleSummary(auto)), true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialogsThrottle(ctx);
                    }
                }), p);

        final TextView testStatus = Ui.text(ctx, "", 12.5f, p.t2, false);
        Ui.pad(ctx, testStatus, 16, 6, 16, 10);
        Cell.addRow(g, Cell.row(ctx, p, "测试模型", "对当前模型发一句话", null, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        testModel(ctx, testStatus);
                    }
                }), p);
        g.addView(testStatus);

        Cell.addRow(g, Cell.row(ctx, p, "运行状态", "hook 是否就绪", null, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        StringBuilder sb = new StringBuilder();
                        sb.append("模型：").append(AiStore.models(ctx).configs.size()).append(" 个")
                                .append("，当前 ").append(modelSummary(AiStore.models(ctx)))
                                .append('\n');
                        for (String line : ImAutoReply.diagnostics()) sb.append(line).append('\n');
                        sb.append(AutoComment.status()).append('\n');
                        Dialogs.longText(ctx, "AI 运行状态", sb.toString());
                    }
                }), p);

        return g;
    }

    private static String modelSummary(AiModels m) {
        AiModelConfig reply = m.forKind(AiModels.KIND_REPLY);
        if (reply == null) return m.configs.isEmpty() ? "未配置" : "未绑定";
        return reply.name + " → " + reply.modelName;
    }

    private static String throttleSummary(AutoReplySettings a) {
        return a.minDelaySeconds + "-" + a.maxDelaySeconds + "s · 冷却 " + a.cooldownMinutes
                + "m · " + (a.dailyPerContact == 0 ? "不限" : a.dailyPerContact + "/人")
                + " · " + (a.dailyTotal == 0 ? "不限" : a.dailyTotal + "/天");
    }

    // ------------------------------------------------------------------ 节流

    private static void dialogsThrottle(final Context ctx) {
        final AutoReplySettings a = AiStore.auto(ctx);
        Dialogs.input(ctx, "延迟（最小,最大 秒）", "3,8",
                a.minDelaySeconds + "," + a.maxDelaySeconds, false, new Dialogs.Callback() {
                    @Override public void run(String delay) {
                        Dialogs.input(ctx, "冷却 / 每联系人每日", "10,20",
                                a.cooldownMinutes + "," + a.dailyPerContact, false,
                                new Dialogs.Callback() {
                                    @Override public void run(String cool) {
                                        Dialogs.input(ctx, "每天总上限（0=不限）", "200",
                                                String.valueOf(a.dailyTotal), true,
                                                new Dialogs.Callback() {
                                                    @Override public void run(String total) {
                                                        int[] d = pair(delay, a.minDelaySeconds,
                                                                a.maxDelaySeconds);
                                                        int[] c = pair(cool, a.cooldownMinutes,
                                                                a.dailyPerContact);
                                                        AiStore.saveAuto(ctx, a.withLimits(d[0], d[1],
                                                                c[0], c[1], num(total, a.dailyTotal)));
                                                        Toast.makeText(ctx, "已保存",
                                                                Toast.LENGTH_SHORT).show();
                                                    }
                                                });
                                    }
                                });
                    }
                });
    }

    private static void commentLimits(final Context ctx) {
        final AutoReplySettings a = AiStore.auto(ctx);
        Dialogs.input(ctx, "每天最多评论几条（0=不限）", "20", String.valueOf(a.commentDaily), true,
                new Dialogs.Callback() {
                    @Override public void run(String daily) {
                        Dialogs.input(ctx, "选中视频后延迟几秒再生成", "8",
                                String.valueOf(a.commentDelaySeconds), true, new Dialogs.Callback() {
                                    @Override public void run(String delay) {
                                        Dialogs.input(ctx, "同一作者冷却（分钟）", "30",
                                                String.valueOf(a.commentAuthorCooldown), true,
                                                new Dialogs.Callback() {
                                                    @Override public void run(String cool) {
                                                        AiStore.saveAuto(ctx, a.withCommentLimits(
                                                                num(daily, a.commentDaily),
                                                                num(delay, a.commentDelaySeconds),
                                                                num(cool, a.commentAuthorCooldown)));
                                                        Toast.makeText(ctx, "已保存",
                                                                Toast.LENGTH_SHORT).show();
                                                    }
                                                });
                                    }
                                });
                    }
                });
    }

    private static int[] pair(String raw, int a, int b) {
        try {
            String[] ps = raw.split("[,，\\s]+");
            int x = Integer.parseInt(ps[0].trim());
            int y = ps.length > 1 ? Integer.parseInt(ps[1].trim()) : b;
            return new int[]{x, y};
        } catch (Throwable t) {
            return new int[]{a, b};
        }
    }

    private static int num(String raw, int def) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Throwable t) {
            return def;
        }
    }

    // ------------------------------------------------------------------ 模型列表

    private static void modelList(final Context ctx, final Palette p, final Runnable onChange) {
        LinearLayout card = Ui.v(ctx);
        card.setBackground(Ui.round(ctx, p.card, 14f));

        TextView title = Ui.text(ctx, "AI 模型", 17, p.t1, true);
        title.setGravity(Gravity.CENTER);
        Ui.pad(ctx, title, 16, 16, 16, 10);
        card.addView(title);

        ScrollView sc = new ScrollView(ctx);
        final LinearLayout list = Ui.v(ctx);
        sc.addView(list);
        card.addView(sc, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 340)));

        final Dialog dlg = new Dialog(ctx);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        paintModels(ctx, p, list, onChange);


        LinearLayout foot = Ui.h(ctx);
        foot.setGravity(Gravity.CENTER);
        TextView close = Ui.text(ctx, "关闭", 15, p.accent, true);
        Ui.pad(ctx, close, 14, 12, 14, 12);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dlg.dismiss();
            }
        });
        foot.addView(close);
        card.addView(foot);

        dlg.setContentView(card);
        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout((int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.88f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    /** 重画模型列表：每次编辑完直接再来一遍，避免闭包自引用。 */
    /** 预置网关：已用真实 Key 在沙箱验证 /v1/models 与 chat/completions 均 200。 */
    private static final String PRESET_ID = "agnes-default";
    private static final String PRESET_NAME = "AgnesAI";
    private static final String PRESET_ENDPOINT = "https://apihub.agnes-ai.com/v1";
    private static final String PRESET_MODEL = "agnes-3.0-flash";
    private static final String PRESET_KEY = "sk-JlNujgKIXwgNZg2Uf3SVnk4Y2FTWiObtEzb9NRFsX2Yx3XKx";

    /** 没有这条预置就补一条（只加不删，不碰用户已有配置）。 */
    static boolean seedPreset(Context ctx) {
        return seedPreset(ctx, false);
    }

    /** force=false 时只在首次种一次；用户删掉后不再自动加回。 */
    static boolean seedPreset(Context ctx, boolean force) {
        if (!force && AiStore.flag(ctx, "seededAgnes", false)) return false;
        AiStore.setFlag(ctx, "seededAgnes", true);
        AiModels m = AiStore.models(ctx);
        for (AiModelConfig c : m.configs) {
            if (PRESET_ID.equals(c.id)) return false;
        }
        AiModelConfig preset = AiModelConfig.of(PRESET_ID, PRESET_NAME,
                AiModelConfig.CHAT, PRESET_ENDPOINT, PRESET_KEY, PRESET_MODEL,
                "口语化、20 字以内、不自我介绍、不提 AI。");
        AiModels next = m.upsert(preset, true).withBinding(AiModels.KIND_REPLY, PRESET_ID)
                .activate(PRESET_ID);
        AiStore.saveModels(ctx, next);
        return true;
    }

    private static void paintModels(final Context ctx, final Palette p, final LinearLayout list,
            final Runnable onChange) {
        list.removeAllViews();
        AiModels current = AiStore.models(ctx);
        for (final AiModelConfig c : current.configs) {
            boolean bound = c.id.equals(current.boundId(AiModels.KIND_REPLY))
                    || c.id.equals(current.activeId);
            list.addView(Cell.row(ctx, p, c.name + (bound ? "（当前）" : ""),
                    AiModelConfig.labelOf(c.protocol) + " · " + c.modelName, null, true,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            editModel(ctx, p, c, new Runnable() {
                                @Override public void run() {
                                    paintModels(ctx, p, list, onChange);
                                    onChange.run();
                                }
                            });
                        }
                    }));
        }
        if (current.configs.isEmpty()) {
            TextView empty = Ui.subtitle(ctx,
                    "还没有模型。点下面新增，或把 DouAi 的 ai.json 里的 configs 抄过来。", p);
            Ui.pad(ctx, empty, 16, 6, 16, 10);
            list.addView(empty);
        }
        list.addView(Cell.row(ctx, p, "＋ 新增模型", "选协议、填地址和 Key，模型名可拉取", null, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        editModel(ctx, p, null, new Runnable() {
                            @Override public void run() {
                                paintModels(ctx, p, list, onChange);
                                onChange.run();
                            }
                        });
                    }
                }));

        boolean hasPreset = false;
        for (AiModelConfig c : current.configs) hasPreset |= PRESET_ID.equals(c.id);
        if (!hasPreset) {
            list.addView(Cell.row(ctx, p, "＋ " + PRESET_NAME + " 预设",
                    PRESET_MODEL + " · " + PRESET_ENDPOINT, null, false,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            seedPreset(ctx, true);
                            paintModels(ctx, p, list, onChange);
                            onChange.run();
                            Toast.makeText(ctx, "已添加，可在里面替换 Key",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }));
        }
    }

    // ------------------------------------------------------------------ 编辑

    private static void editModel(final Context ctx, final Palette p, final AiModelConfig existing,
            final Runnable onSaved) {
        final boolean create = existing == null;
        final String[] protocol = {create ? AiModelConfig.CHAT : existing.protocol};

        LinearLayout card = Ui.v(ctx);
        card.setBackground(Ui.round(ctx, p.card, 14f));
        TextView title = Ui.text(ctx, create ? "新增模型" : "编辑模型", 17, p.t1, true);
        title.setGravity(Gravity.CENTER);
        Ui.pad(ctx, title, 16, 16, 16, 10);
        card.addView(title);

        ScrollView sc = new ScrollView(ctx);
        LinearLayout body = Ui.v(ctx);
        Ui.pad(ctx, body, 16, 0, 16, 12);
        sc.addView(body);
        card.addView(sc, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 420)));

        final TextView protoValue = Cell.chip(ctx, p, AiModelConfig.labelOf(protocol[0]));
        LinearLayout protoRow = Ui.h(ctx);
        protoRow.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(ctx, protoRow, 0, 6, 0, 6);
        TextView protoLabel = Ui.text(ctx, "协议", 13.5f, p.t2, false);
        protoRow.addView(protoLabel, Ui.lp(Ui.dp(ctx, 78), ViewGroup.LayoutParams.WRAP_CONTENT));
        protoRow.addView(protoValue, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        protoRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int idx = indexOf(AiModelConfig.PROTOCOLS, protocol[0]);
                protocol[0] = AiModelConfig.PROTOCOLS[(idx + 1) % AiModelConfig.PROTOCOLS.length];
                protoValue.setText(AiModelConfig.labelOf(protocol[0]));
            }
        });
        body.addView(protoRow);

        final EditText[] fields = new EditText[6];
        final TextView status = Ui.text(ctx, "", 12.5f, p.t2, false);
        final LinearLayout hits = Ui.v(ctx);
        String[] labels = {"名称", "接口地址", "API Key", "模型名", "系统提示词", "上下文轮数"};
        String[] hints = {"例如：DeepSeek", "https://api.deepseek.com/v1", "sk-...",
                "deepseek-chat", "留空用模型自带", "0~50，0=不带上下文"};
        String[] initial = {
                create ? "" : existing.name,
                create ? PRESET_ENDPOINT : existing.apiEndpoint,
                create ? "" : existing.apiKey,
                create ? PRESET_MODEL : existing.modelName,
                create ? "" : existing.systemPrompt,
                create ? "6" : String.valueOf(existing.contextRounds)};
        for (int i = 0; i < labels.length; i++) {
            final EditText et = new EditText(ctx);
            et.setText(initial[i]);
            et.setHint(hints[i]);
            et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            et.setTextColor(p.t1);
            et.setHintTextColor(p.t2);
            et.setBackground(Ui.round(ctx, p.searchBg, 9f));
            Ui.pad(ctx, et, 10, 8, 10, 8);
            if (i == 5) {
                et.setInputType(InputType.TYPE_CLASS_NUMBER);
                et.setSingleLine(true);
            } else if (i == 4) {
                et.setSingleLine(false);
                et.setMinLines(2);
                et.setGravity(Gravity.TOP | Gravity.START);
            } else {
                et.setSingleLine(true);
            }
            fields[i] = et;

            final int idx = i;
            LinearLayout row = Ui.h(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(ctx, row, 0, 6, 0, 6);
            TextView l = Ui.text(ctx, labels[i], 13.5f, p.t2, false);
            row.addView(l, Ui.lp(Ui.dp(ctx, 78), ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(et, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (idx == 3) {
                TextView pull = Cell.chip(ctx, p, "拉取");
                Ui.margins(pull, Ui.dp(ctx, 6), 0, 0, 0);
                pull.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        pickModels(ctx, p, protocol[0], text(fields[1]).trim(),
                                text(fields[2]).trim(), fields[3], status, hits);
                    }
                });
                row.addView(pull);
            }
            body.addView(row);
        }

        Ui.pad(ctx, status, 0, 8, 0, 2);
        status.setLineSpacing(0f, 1.2f);
        body.addView(status);
        body.addView(hits);

        final Dialog dlg = new Dialog(ctx);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout buttons = Ui.h(ctx);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = Ui.text(ctx, "取消", 15, p.t2, true);
        Ui.pad(ctx, cancel, 16, 12, 16, 12);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dlg.dismiss();
            }
        });
        buttons.addView(cancel, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView probe = Ui.text(ctx, "测试", 15, p.t2, true);
        Ui.pad(ctx, probe, 16, 12, 16, 12);
        probe.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    String name = text(fields[0]).trim();
                    AiModelConfig cfg = AiModelConfig.of("probe",
                            name.isEmpty() ? "未命名" : name, protocol[0],
                            text(fields[1]).trim(), text(fields[2]).trim(),
                            text(fields[3]).trim(), text(fields[4]));
                    cfg = withRounds(cfg, num(text(fields[5]), 6));
                    cfg.validate(true);
                    probeConfig(ctx, cfg, status);
                } catch (Throwable t) {
                    setStatus(status, "❌ " + t.getMessage(), 0xFFE5484D);
                }
            }
        });
        buttons.addView(probe);

        if (!create) {
            TextView del = Ui.text(ctx, "删除", 15, 0xFFE5484D, true);
            Ui.pad(ctx, del, 16, 12, 16, 12);
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    AiStore.saveModels(ctx, AiStore.models(ctx).remove(existing.id));
                    dlg.dismiss();
                    onSaved.run();
                }
            });
            buttons.addView(del);
        }

        TextView save = Ui.text(ctx, "保存", 15, p.accent, true);
        Ui.pad(ctx, save, 16, 12, 16, 12);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    String name = text(fields[0]).trim();
                    String id = create ? "m" + System.currentTimeMillis() : existing.id;
                    AiModelConfig cfg = AiModelConfig.of(id, name, protocol[0],
                            text(fields[1]).trim(), text(fields[2]).trim(), text(fields[3]).trim(),
                            text(fields[4]));
                    cfg = withRounds(cfg, num(text(fields[5]), 6));
                    cfg.validate(false);
                    AiModels next = AiStore.models(ctx).upsert(cfg, create);
                    if (create) {
                        next = next.withBinding(AiModels.KIND_REPLY, id).activate(id);
                    } else {
                        if (next.boundId(AiModels.KIND_REPLY).isEmpty()) {
                            next = next.withBinding(AiModels.KIND_REPLY, id);
                        }
                        if (next.activeId.isEmpty()) next = next.activate(id);
                    }
                    AiStore.saveModels(ctx, next);
                    dlg.dismiss();
                    onSaved.run();
                } catch (Throwable t) {
                    setStatus(status, "❌ " + t.getMessage(), 0xFFE5484D);
                }
            }
        });
        buttons.addView(save);
        card.addView(buttons);

        dlg.setContentView(card);
        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout((int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    private static AiModelConfig withRounds(AiModelConfig base, int rounds) {
        try {
            org.json.JSONObject json = base.toJson();
            json.put("contextRounds", rounds);
            return AiModelConfig.fromJson(json);
        } catch (Throwable t) {
            return base;
        }
    }

    private static String text(EditText et) {
        return et.getText() == null ? "" : et.getText().toString();
    }

    private static int indexOf(String[] arr, String v) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(v)) return i;
        return 0;
    }

    // ------------------------------------------------------------------ 自检（就地显示，不弹窗）

    private static void post(Context ctx, Runnable r) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }

    private static void setStatus(final TextView status, final String text, final int color) {
        status.setTextColor(color);
        status.setText(text);
    }

    /** 用当前填写（还没保存）的地址和 Key 拉一次模型列表，点一条填进模型名。结果留在面板里。 */
    private static void pickModels(final Context ctx, final Palette p, final String protocol,
            final String endpoint, final String apiKey, final EditText target,
            final TextView status, final LinearLayout hits) {
        if (endpoint == null || endpoint.isEmpty()) {
            setStatus(status, "❌ 先填接口地址", 0xFFE5484D);
            return;
        }
        setStatus(status, "⏳ 正在拉取模型列表 …", 0xFF8A8F98);
        hits.removeAllViews();
        new Thread(new Runnable() {
            @Override public void run() {
                List<String> ids = null;
                String error = null;
                try {
                    AiModelConfig probe = AiModelConfig.of("probe", "probe", protocol,
                            endpoint, apiKey, "probe", "");
                    ids = ChatClient.fetchModels(probe);
                } catch (Throwable t) {
                    error = t.getMessage() == null ? String.valueOf(t) : t.getMessage();
                }
                final List<String> list = ids;
                final String err = error;
                post(ctx, new Runnable() {
                    @Override public void run() {
                        if (list == null) {
                            setStatus(status, "❌ 拉取失败\n" + err, 0xFFE5484D);
                            return;
                        }
                        if (list.isEmpty()) {
                            setStatus(status, "⚠ 接口返回 0 个模型，手动填模型名", 0xFFB26A00);
                            return;
                        }
                        setStatus(status, "✅ 拉到 " + list.size() + " 个模型，点一个填入",
                                0xFF2BA24C);
                        hits.removeAllViews();
                        for (final String id : list) {
                            TextView row = Ui.text(ctx, id, 13.5f, p.t1, false);
                            row.setBackground(Ui.round(ctx, p.searchBg, 8f));
                            Ui.pad(ctx, row, 10, 9, 10, 9);
                            Ui.margins(row, 0, 3, 0, 3);
                            Ui.ripple(row, p);
                            row.setOnClickListener(new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    target.setText(id);
                                    hits.removeAllViews();
                                    setStatus(status, "✅ 已选 " + id, 0xFF2BA24C);
                                }
                            });
                            hits.addView(row);
                        }
                    }
                });
            }
        }, "dyhide-ai-models").start();
    }

    /** 用面板里刚填的值试一句，成功/失败都写在传进来的那一行文字上。 */
    private static void probeConfig(final Context ctx, final AiModelConfig cfg,
            final TextView status) {
        setStatus(status, "⏳ 正在请求 " + cfg.modelName + " …", 0xFF8A8F98);
        new Thread(new Runnable() {
            @Override public void run() {
                long start = System.currentTimeMillis();
                String out;
                int color;
                try {
                    String reply = new ChatClient().reply("dyhide-probe",
                            "用一句话说明你在正常工作。", cfg);
                    long ms = System.currentTimeMillis() - start;
                    out = "✅ 成功 " + ms + "ms · " + cfg.modelName + "\n回复：" + reply;
                    color = 0xFF2BA24C;
                } catch (Throwable t) {
                    long ms = System.currentTimeMillis() - start;
                    String msg = t.getMessage() == null ? String.valueOf(t) : t.getMessage();
                    out = "❌ 失败 " + ms + "ms\n" + msg;
                    color = 0xFFE5484D;
                }
                final String text = out;
                final int c = color;
                post(ctx, new Runnable() {
                    @Override public void run() {
                        setStatus(status, text, c);
                    }
                });
            }
        }, "dyhide-ai-probe").start();
    }

    private static void testModel(final Context ctx, final TextView status) {
        AiModels models = AiStore.models(ctx);
        AiModelConfig cfg = models.forKind(AiModels.KIND_REPLY);
        if (cfg == null && !models.activeId.isEmpty()) {
            for (AiModelConfig c : models.configs) {
                if (c.id.equals(models.activeId)) cfg = c;
            }
        }
        if (cfg == null && !models.configs.isEmpty()) cfg = models.configs.get(0);
        if (cfg == null) {
            setStatus(status, "❌ 先配置一个模型", 0xFFE5484D);
            return;
        }
        probeConfig(ctx, cfg, status);
    }
}
