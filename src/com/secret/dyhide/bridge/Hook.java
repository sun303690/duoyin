package com.secret.dyhide.bridge;

import java.lang.reflect.Member;

/**
 * 与旧版 XC_MethodHook 同形的钩子回调，便于把 12k 行既有代码原样迁到 Modern API 102。
 * 迁移只做符号替换（XC_MethodHook → Hook），语义不变。
 */
public abstract class Hook {

    protected void beforeHookedMethod(Param param) throws Throwable {}

    protected void afterHookedMethod(Param param) throws Throwable {}

    /** 框架调用：before 阶段，异常只记日志不影响宿主 */
    final void callBefore(Param p) {
        try {
            beforeHookedMethod(p);
        } catch (Throwable t) {
            Xp.log("hook before error: " + t);
        }
    }

    /** 框架调用：after 阶段 */
    final void callAfter(Param p) {
        try {
            afterHookedMethod(p);
        } catch (Throwable t) {
            Xp.log("hook after error: " + t);
        }
    }

    /** 兼容旧代码里偶尔出现的 param.method 判空 */
    static String describe(Member m) {
        return m == null ? "?" : m.getName();
    }
}
