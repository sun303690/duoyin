package com.secret.dyhide;

import com.secret.dyhide.bridge.LoadParam;
import com.secret.dyhide.bridge.Xp;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * Modern API 102 入口。等价于旧版的 .handleLoadPackage。
 * 由 META-INF/xposed/java_init.list 指定。
 */
public class DyModule extends XposedModule {

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        Xp.attach(this);
        Xp.log("module loaded: api=" + getApiVersion()
                + " framework=" + getFrameworkName() + " " + getFrameworkVersion()
                + " process=" + (param == null ? "?" : param.getProcessName()));
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        Xp.attach(this);
        if (param == null) return;
        try {
            if (!MainHook.TARGET_PKG.equals(param.getPackageName())) return;
            Xp.log("package loaded: " + param.getPackageName()
                    + " first=" + param.isFirstPackage());
            MainHook.handleLoadPackage(new LoadParam(
                    param.getPackageName(),
                    param.getDefaultClassLoader(),
                    param.getApplicationInfo(),
                    param.isFirstPackage() ? param.getPackageName() : "",
                    param.isFirstPackage()));
        } catch (Throwable t) {
            Xp.log("onPackageLoaded failed: " + t);
        }
    }
}
