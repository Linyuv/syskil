package io.syskil.module;

import io.syskil.core.AppRule;
import io.syskil.core.CamMode;
import io.syskil.core.Policy;

import java.nio.ByteBuffer;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * Frame layer for BLACK and REPLACE camera modes.
 *
 * <p>Camera2 and CameraX hand frames to the app as {@code android.media.Image}
 * objects taken from an {@code ImageReader}; preview and analysis both go
 * through {@code acquireNextImage}/{@code acquireLatestImage}. In BLACK mode
 * every acquired image has its planes zeroed, so the app sees a valid,
 * correctly sized, black frame and never a sensor pixel. REPLACE additionally
 * loads {@code /data/local/tmp/syskil/camera_replacement.yuv} (NV21 at the
 * same size) and copies it over the frame, so apps that "check the camera
 * works" see a picture.
 *
 * <p>The legacy {@code Camera.PreviewCallback} path is covered by zeroing the
 * {@code byte[]} the framework hands to {@code onPreviewFrame}.
 */
final class FrameSuppressor {

    private static final java.util.concurrent.atomic.AtomicBoolean INSTALLED =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private FrameSuppressor() {}

    static void addTo(SyskilHook host) {
        if (!INSTALLED.compareAndSet(false, true)) return;
        Class<?> reader;
        try {
            reader = Class.forName("android.media.ImageReader", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            return;
        }
        XC_MethodHook blacken = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!blackFrames(host)) return;
                Object image = param.getResult();
                if (image != null) suppress(image, replaceImage(host));
            }
        };
        for (String m : new String[]{"acquireNextImage", "acquireLatestImage"}) {
            try {
                XposedBridge.hookAllMethods(reader, m, blacken);
            } catch (Throwable ignored) {
            }
        }
        try {
            Class<?> camera = Class.forName("android.hardware.Camera", false, ClassLoader.getSystemClassLoader());
            XposedBridge.hookAllMethods(camera, "setPreviewCallback", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!blackFrames(host) || param.args.length != 1) return;
                    Object cb = param.args[0];
                    if (cb instanceof android.hardware.Camera.PreviewCallback original) {
                        param.args[0] = (android.hardware.Camera.PreviewCallback)
                                (data, cam) -> {
                                    if (data != null) java.util.Arrays.fill(data, (byte) 0);
                                    original.onPreviewFrame(data, cam);
                                };
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static boolean blackFrames(SyskilHook host) {
        AppRule r = host.rule();
        int lvl = SyskilHook.cameraLevel(r);
        return lvl == CamMode.BLACK || lvl == CamMode.REPLACE;
    }

    private static byte[] replacement;
    private static boolean replacementLoaded;

    private static byte[] replaceImage(SyskilHook host) {
        if (!replacementLoaded) {
            replacementLoaded = true;
            File f = new File(io.syskil.core.RuleStore.DIR + "/camera_replacement.yuv");
            if (f.exists() && f.length() > 0 && f.length() < 64L * 1024 * 1024) {
                try (FileInputStream in = new FileInputStream(f)) {
                    replacement = in.readAllBytes();
                } catch (IOException ignored) {
                }
            }
        }
        return replacement;
    }

    private static void suppress(Object image, byte[] replacement) {
        Object planes = SyskilHook.getField(image, "mPlanes");
        if (!(planes instanceof Object[] arr)) return;
        for (Object plane : arr) {
            try {
                ByteBuffer buf = (ByteBuffer) SyskilHook.getField(plane, "mBuffer");
                if (buf == null) continue;
                ByteBuffer dup = buf.duplicate();
                if (replacement != null && replacement.length >= dup.remaining()) {
                    dup.put(replacement, 0, dup.remaining());
                } else {
                    byte[] zero = new byte[Math.min(dup.remaining(), 64 * 1024)];
                    while (dup.hasRemaining()) dup.put(zero, 0, Math.min(zero.length, dup.remaining()));
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
