package io.syskil.module;

import android.app.AndroidAppHelper;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Xposed entry point. LSPosed reads the class name from
 * {@code META-INF/xposed/java_init.list} and instantiates it inside every
 * scoped process (the manager keeps the scope in sync with the rule list).
 *
 * <p>The entry point deliberately does almost nothing: it only hooks
 * {@code Application.onCreate}, because at
 * {@link #handleLoadPackage} time the package name is not reliably available
 * for isolated and secondary processes. The real install happens once per
 * process, in {@link SyskilHook#install}.
 */
public final class SyskilInit implements IXposedHookLoadPackage, IXposedHookZygoteInit {

    static final String TAG = "Syskil";

    @Override
    public void initZygote(StartupParam startupParam) {
        /* No zygote-wide hooks: everything is per-process and per-package, so
         * nothing is touched in processes without a rule. */
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.classLoader == null) return;
        if ("android".equals(lpparam.packageName)) return;
        try {
            Class<?> app = XposedHelpers.findClass("android.app.Application", lpparam.classLoader);
            XposedHelpers.findAndHookMethod(app, "onCreate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        String pkg = resolvePackage(lpparam);
                        if (pkg == null) return;
                        SyskilHook.install(lpparam, pkg);
                    } catch (Throwable t) {
                        SyskilLog.w("install failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            SyskilLog.w("application hook failed: " + t);
        }
    }

    private static String resolvePackage(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            int uid = android.os.Process.myUid();
            android.content.Context ctx = AndroidAppHelper.currentApplication();
            if (ctx != null) {
                String[] pkgs = ctx.getPackageManager().getPackagesForUid(uid);
                if (pkgs != null && pkgs.length > 0) return pkgs[0];
            }
        } catch (Throwable ignored) {
        }
        return lpparam.packageName;
    }
}
