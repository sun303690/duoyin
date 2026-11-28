package com.secret.dyhide.uikit;

import android.content.Context;
import android.content.res.Configuration;

/**
 * 设计令牌：iOS (Cupertino) 配色，浅色/深色两套。
 * 所有面板、抽屉、独立页共用同一套，避免再出现硬编码粉色。
 */
public final class Palette {

    public final boolean dark;

    public final int bg;        // 页面底
    public final int card;      // 分组卡片
    public final int t1;        // 主文字
    public final int t2;        // 次文字
    public final int sep;       // 分隔线
    public final int accent;    // 系统蓝
    public final int green;     // 开关开
    public final int red;       // 危险
    public final int chipBg;    // 蓝色胶囊底
    public final int searchBg;  // 搜索框底
    public final int grabber;   // 抽屉把手
    public final int swOff;     // 开关关
    public final int swKnob;    // 开关圆点
    public final int groupBg;   // 抽屉背景

    private Palette(boolean dark) {
        this.dark = dark;
        if (dark) {
            bg = 0xFF000000;
            groupBg = 0xFF1C1C1E;
            card = 0xFF1C1C1E;
            t1 = 0xFFFFFFFF;
            t2 = 0xFF8E8E93;
            sep = 0xFF2C2C2E;
            accent = 0xFF0A84FF;
            green = 0xFF30D158;
            red = 0xFFFF453A;
            chipBg = 0x330A84FF;
            searchBg = 0x24EBEBF5;
            grabber = 0xFF3A3A3C;
            swOff = 0xFF39393D;
            swKnob = 0xFFFFFFFF;
        } else {
            bg = 0xFFF2F2F7;
            groupBg = 0xFFF2F2F7;
            card = 0xFFFFFFFF;
            t1 = 0xFF111111;
            t2 = 0xFF8E8E93;
            sep = 0xFFE3E3E8;
            accent = 0xFF007AFF;
            green = 0xFF34C759;
            red = 0xFFFF3B30;
            chipBg = 0x1A007AFF;
            searchBg = 0x1E767680;
            grabber = 0xFFC7C7CC;
            swOff = 0xFFE9E9EB;
            swKnob = 0xFFFFFFFF;
        }
    }

    public static Palette of(Context c) {
        boolean d = false;
        try {
            int mode = c.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            d = mode == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable ignored) {
        }
        return new Palette(d);
    }
}
