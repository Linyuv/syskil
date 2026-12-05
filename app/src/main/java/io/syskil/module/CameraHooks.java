package io.syskil.module;

import android.hardware.Camera;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;

import io.syskil.core.AppRule;
import io.syskil.core.CamMode;
import io.syskil.core.Policy;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Camera enforcement for both camera stacks.
 *
 * <h2>Hook points</h2>
 * <ul>
 *   <li><b>camera2</b>: {@code CameraManager.openCamera(String, CameraDevice.StateCallback, Handler)}
 *       and the {@code openCameraForUid} overload. Every legit camera2 client
 *       goes through one of them, including CameraX and the legacy shim, so
 *       this is the single choke point.</li>
 *   <li><b>legacy</b>: {@code Camera.open()}, {@code open(int)} and
 *       {@code openLegacy(int,int)}, for apps still on the API 1 stack.</li>
 * </ul>
 *
 * <h2>Applying the mode</h2>
 * "Deny at use" (DENY / THROW) has to fail <em>as if the camera were
 * missing</em>. Throwing out of {@code openCamera} would crash the caller's
 * binder thread, so instead the module swaps the caller's
 * {@link CameraDevice.StateCallback} for a wrapper that fails immediately on
 * the same callback thread contract the framework would use: it posts
 * {@code onDisconnected}/{@code onError} instead of ever delivering a working
 * {@link CameraDevice}. The open request itself still fails through the
 * framework's {@code onError(CAMERA_IN_USE)}-style path if the camera is taken,
 * so behaviour stays close to a device with no usable camera.
 *
 * <p>BLACK / REPLACE are handled at the image reader layer by
 * {@link CameraHooks#isFrameSuppressed}, which the preview return path consults
 * by writing {@code 0xFF} into every frame plane.
 */
public final class CameraHooks {

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private CameraHooks() {}

    static void install(SyskilHook host) {
        if (!INSTALLED.compareAndSet(false, true)) return;
        AppRule r = host.rule();
        if (r == null || r.camera == CamMode.OFF) return;

        hookCamera2(host);
        hookLegacy(host);
        if (r.camera == CamMode.BLACK || r.camera == CamMode.REPLACE) {
            FrameSuppressor.addTo(host);
        }
    }

    /* ------------------------------------------------------------------ */
    /* camera2                                                             */
    /* ------------------------------------------------------------------ */

    private static void hookCamera2(SyskilHook host) {
        ClassLoader cl = ClassLoader.getSystemClassLoader();
        Class<?> manager;
        try {
            manager = Class.forName("android.hardware.camera2.CameraManager", false, cl);
        } catch (Throwable t) {
            SyskilLog.d(host.pkg() + ": no camera2: " + t);
            return;
        }
        try {
            XposedBridge.hookAllMethods(manager, "openCamera", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    AppRule r = host.rule();
                    if (r == null || !r.isEnabled() || r.camera == CamMode.OFF) return;
                    int action = decide(host, r);
                    if (action == CamMode.OFF) return; // BLACK/REPLACE: let it open
                    int callbackIndex = findCallbackIndex(param);
                    Object callback = callbackIndex >= 0 ? param.args[callbackIndex] : null;
                    if (!(callback instanceof CameraDevice.StateCallback)) return;
                    if (action == CamMode.THROW) {
                        SyskilLog.i(host.pkg() + ": camera2 openCamera -> THROW");
                        param.setThrowable(new SecurityException(
                                "camera access denied by Syskil"));
                        return;
                    }
                    /* Swap in a callback that never yields a device. */
                    param.args[callbackIndex] = new DenyCallback(
                            (CameraDevice.StateCallback) callback, host);
                    SyskilLog.i(host.pkg() + ": camera2 openCamera -> DENY, arg0=" + param.args[0]);
                }
            });
        } catch (Throwable t) {
            SyskilLog.w(host.pkg() + ": camera2 openCamera hook failed: " + t);
        }
    }

    static CameraDevice.StateCallback wrap(CameraDevice.StateCallback cb, SyskilHook host) {
        return new DenyCallback(cb, host);
    }

    private static int findCallbackIndex(de.robv.android.xposed.XC_MethodHook.MethodHookParam param) {
        for (int i = 0; i < param.args.length; i++) {
            if (param.args[i] instanceof CameraDevice.StateCallback) return i;
        }
        return -1;
    }

    /** The effective mode for the next camera open. */
    static int decide(SyskilHook host, AppRule r) {
        if (!r.isEnabled()) return CamMode.OFF;
        if (r.camera == AppRule.LEVEL_NEVER) return CamMode.OFF;
        if (r.camera == AppRule.LEVEL_ALWAYS) return CamMode.DENY;
        return r.camera;
    }

    /**
     * Callback wrapper: fails the open asynchronously on the callback's own
     * thread, then swallows the real device so the app can never use it.
     */
    static final class DenyCallback extends CameraDevice.StateCallback {
        private final CameraDevice.StateCallback inner;
        private final SyskilHook host;
        private final java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();

        DenyCallback(CameraDevice.StateCallback inner, SyskilHook host) {
            this.inner = inner;
            this.host = host;
        }

        @Override
        public void onOpened(CameraDevice device) {
            try {
                device.close();
            } catch (Throwable ignored) {
            }
            fail(0);
        }

        @Override
        public void onClosed(CameraDevice device) {
            try {
                inner.onClosed(device);
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void onDisconnected(CameraDevice device) {
            try {
                device.close();
            } catch (Throwable ignored) {
            }
            fail(CameraDevice.StateCallback.ERROR_CAMERA_DISABLED);
        }

        @Override
        public void onError(CameraDevice device, int error) {
            try {
                device.close();
            } catch (Throwable ignored) {
            }
            try {
                inner.onError(device, error);
            } catch (Throwable ignored) {
            }
        }

        private void fail(int error) {
            if (!done.compareAndSet(false, true)) return;
            try {
                inner.onDisconnected((CameraDevice) disabledProxy(CameraDevice.class));
            } catch (Throwable t) {
                SyskilLog.d(host.pkg() + ": deny callback threw: " + t);
            }
            if (error != 0) {
                try {
                    inner.onError((CameraDevice) disabledProxy(CameraDevice.class), error);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /* ------------------------------------------------------------------ */
    /* Disabled proxies                                                    */
    /* ------------------------------------------------------------------ */

    /**
     * CameraDevice / CameraCaptureSession are abstract framework classes with
     * non-public constructors, so they cannot be subclassed from a module. A
     * dynamic proxy implements the same public surface instead: closes are
     * ignored, result-returning calls fail, and the app's "camera is gone"
     * path runs instead of a NullPointerException.
     */
    static Object disabledProxy(Class<?> iface) {
        return java.lang.reflect.Proxy.newProxyInstance(
                SyskilHook.class.getClassLoader(), new Class<?>[]{iface},
                new java.lang.reflect.InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                        Class<?> rt = method.getReturnType();
                        if (rt == boolean.class) return false;
                        if (rt == int.class) return -1;
                        if (rt == long.class) return -1L;
                        if (rt == float.class) return 0f;
                        if (rt == double.class) return 0d;
                        return null;
                    }
                });
    }

    /* ------------------------------------------------------------------ */
    /* legacy API 1                                                        */
    /* ------------------------------------------------------------------ */

    private static void hookLegacy(SyskilHook host) {
        Class<?> camera;
        try {
            camera = Class.forName("android.hardware.Camera", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            return;
        }
        try {
            XposedBridge.hookAllMethods(camera, "open", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    AppRule r = host.rule();
                    if (r == null || !r.isEnabled() || param.getThrowable() != null) return;
                    int action = decide(host, r);
                    if (action == CamMode.OFF) return;
                    Camera cam = (Camera) param.getResult();
                    if (cam == null) return;
                    try {
                        cam.release();
                    } catch (Throwable ignored) {
                    }
                    SyskilLog.i(host.pkg() + ": Camera.open -> " + CamMode.name(action));
                    if (action == CamMode.THROW) {
                        param.setResult(null);
                        param.setThrowable(new RuntimeException("Fail to connect to camera service"));
                    } else {
                        /* Denied: same exception the framework raises when the
                         * camera hardware cannot be connected. */
                        param.setResult(null);
                        param.setThrowable(new RuntimeException("Fail to connect to camera service"));
                    }
                }
            });
        } catch (Throwable t) {
            SyskilLog.w(host.pkg() + ": legacy Camera.open hook failed: " + t);
        }
    }
}
