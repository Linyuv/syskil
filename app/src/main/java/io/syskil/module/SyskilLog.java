package io.syskil.module;

import android.util.Log;

import de.robv.android.xposed.XposedBridge;

/**
 * Tiny logger. Never throws, and drops the stack-allocating Log call when the
 * debug flag is off so the hook hot path stays cheap.
 */
public final class SyskilLog {

    private static volatile boolean verbose = false;

    private SyskilLog() {}

    public static void setVerbose(boolean v) {
        verbose = v;
    }

    public static void d(String msg) {
        if (verbose) i(msg);
    }

    public static void i(String msg) {
        try {
            Log.i(SyskilInit.TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            XposedBridge.log(SyskilInit.TAG + ": " + msg);
        } catch (Throwable ignored) {
        }
    }

    public static void w(String msg) {
        try {
            Log.w(SyskilInit.TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            XposedBridge.log(SyskilInit.TAG + " W: " + msg);
        } catch (Throwable ignored) {
        }
    }

    public static void w(String msg, Throwable t) {
        w(msg + ": " + t);
    }
}
