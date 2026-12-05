package io.syskil.module;

import io.syskil.core.AppRule;
import io.syskil.core.CamMode;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * WebView page loads.
 *
 * <p>{@code WebView.loadUrl} / {@code loadData} / {@code loadDataWithBaseURL}
 * are refused before the first navigation: the page never fetches, so no
 * subresource request is ever made from the WebView's own networking stack
 * (which on some devices runs in the sandboxed renderer process, where our
 * hooks cannot reach). This is the reliable "block WebView" switch; the
 * generic socket hooks cover {@code WebResourceRequest} paths on the app
 * side.
 */
public final class WebViewHooks {

    private static final java.util.concurrent.atomic.AtomicBoolean INSTALLED =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private WebViewHooks() {}

    public static void install(SyskilHook host) {
        if (!INSTALLED.compareAndSet(false, true)) return;
        AppRule r = host.rule();
        if (!io.syskil.core.Policy.webviewBlocked(r)) return;
        Class<?> web;
        try {
            web = Class.forName("android.webkit.WebView", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            return;
        }
        XC_MethodHook refuse = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!io.syskil.core.Policy.webviewBlocked(host.rule())) return;
                SyskilLog.i(host.pkg() + ": WebView load -> blocked");
                param.setResult(null); // navigation is simply a no-op
            }
        };
        for (String m : new String[]{"loadUrl", "loadData", "loadDataWithBaseURL",
                "postUrl", "evaluateJavascript"}) {
            try {
                XposedBridge.hookAllMethods(web, m, refuse);
            } catch (Throwable ignored) {
            }
        }
    }
}
