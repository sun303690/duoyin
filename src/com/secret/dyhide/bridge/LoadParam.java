package com.secret.dyhide.bridge;

import android.content.pm.ApplicationInfo;

/** 旧版 XC_LoadPackage.LoadPackageParam 的等价物。 */
public final class LoadParam {

    public final String packageName;
    public final ClassLoader classLoader;
    public final ApplicationInfo appInfo;
    public final String processName;
    public final boolean firstPackage;

    public LoadParam(String packageName, ClassLoader classLoader,
                     ApplicationInfo appInfo, String processName, boolean firstPackage) {
        this.packageName = packageName;
        this.classLoader = classLoader;
        this.appInfo = appInfo;
        this.processName = processName == null ? packageName : processName;
        this.firstPackage = firstPackage;
    }
}
