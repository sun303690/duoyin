package com.secret.dyhide;

/** 构建版本戳：由 build.sh 在编译前改写，用来判断「模块换了新包」而不是「抖音升了版」。 */
public final class BuildInfo {
    public static final String BUILD = "dev";
    private BuildInfo() {}
}
