package io.syskil.module;

import io.syskil.core.AppRule;
import io.syskil.core.CamMode;
import io.syskil.core.MicMode;
import io.syskil.core.NetMode;
import io.syskil.core.Policy;

import java.io.IOException;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Installs everything for one target process, exactly once.
 *
 * <p>Hook groups are independent: a group that fails to install (vendor
 * modified AudioRecord, missing WebView, ...) logs and is skipped without
 * taking the others down.
 */
public final class SyskilHook {

    private static final java.util.concurrent.atomic.AtomicBoolean INSTALLED =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private final XC_LoadPackage.LoadPackageParam lpparam;
    private final String pkg;
    private final RuleReader rules;
    private final android.content.Context context;
    private volatile AppRule fallbackRule;

    private SyskilHook(XC_LoadPackage.LoadPackageParam lpparam, String pkg) {
        this.lpparam = lpparam;
        this.pkg = pkg;
        this.rules = new RuleReader(pkg);
        android.content.Context ctx = null;
        try {
            ctx = android.app.AndroidAppHelper.currentApplication();
        } catch (Throwable ignored) {
        }
        this.context = ctx;
    }

    public static void install(XC_LoadPackage.LoadPackageParam lpparam, String pkg) {
        if (!INSTALLED.compareAndSet(false, true)) return;
        new SyskilHook(lpparam, pkg).run();
    }

    private void run() {
        AppRule r = rules.rule();
        this.fallbackRule = r;
        if (r == null || !r.isEnabled() || r.isNoOp()) {
            SyskilLog.d(pkg + ": no rule, nothing installed");
            return;
        }
        SyskilLog.i("installing for " + pkg + " (" + r + ") uid=" + android.os.Process.myUid());

        safe("camera", () -> CameraHooks.install(this));
        safe("microphone", () -> MicrophoneHooks.install(this));
        safe("network", () -> NetworkHooks.install(this));
        safe("webview", () -> WebViewHooks.install(this));
    }

    private void safe(String name, Runnable job) {
        try {
            job.run();
        } catch (Throwable t) {
            SyskilLog.w(pkg + ": " + name + " hooks failed: " + t);
        }
    }

    /* ------------------------------------------------------------------ */
    /* State shared with the hook groups                                   */
    /* ------------------------------------------------------------------ */

    /** The rule in force for this process; never null once installed. */
    AppRule rule() {
        AppRule r = null;
        try {
            r = rules.rule();
        } catch (Throwable ignored) {
        }
        return r != null ? r : fallbackRule;
    }

    String pkg() {
        return pkg;
    }

    android.content.Context context() {
        return context;
    }

    ClassLoader classLoader() {
        return lpparam.classLoader;
    }

    /* ------------------------------------------------------------------ */
    /* Effective levels, resolved from rule + special levels               */
    /* ------------------------------------------------------------------ */

    static boolean enabled(AppRule r) {
        return r != null && r.isEnabled();
    }

    static int cameraLevel(AppRule r) {
        if (!enabled(r) || r.camera == CamMode.OFF) return CamMode.OFF;
        if (r.camera == AppRule.LEVEL_NEVER) return CamMode.OFF;
        if (r.camera == AppRule.LEVEL_ALWAYS) return CamMode.DENY;
        return r.camera;
    }

    static int micLevel(AppRule r) {
        if (!enabled(r) || r.mic == MicMode.OFF) return MicMode.OFF;
        if (r.mic == AppRule.LEVEL_NEVER) return MicMode.OFF;
        if (r.mic == AppRule.LEVEL_ALWAYS) return MicMode.DENY;
        return r.mic;
    }

    /* ------------------------------------------------------------------ */
    /* Reflection helpers (vendor ROMs rename and move things)             */
    /* ------------------------------------------------------------------ */

    static Object getField(Object target, String name) {
        if (target == null) return null;
        try {
            Class<?> c = target.getClass();
            while (c != null && c != Object.class) {
                try {
                    java.lang.reflect.Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(target);
                } catch (NoSuchFieldException e) {
                    c = c.getSuperclass();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
