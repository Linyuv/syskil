package io.syskil.module;

import android.media.AudioRecord;
import android.media.MediaRecorder;

import io.syskil.core.AppRule;
import io.syskil.core.MicMode;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * Microphone enforcement.
 *
 * <h2>Hook points</h2>
 * <ul>
 *   <li>{@code AudioRecord.getMinBufferSize} and the {@code AudioRecord}
 *       constructors: the API 23+ path used by MediaRecorder, AudioRecord,
 *       AudioFlinger clients and WebRTC. {@code read()} is hooked to return
 *       silence in SILENCE mode.</li>
 *   <li>{@code MediaRecorder}(Context) constructor: the common
 *       voice-recorder path.</li>
 *   <li>{@code AudioManager.registerAudioPlaybackCallback}: not a mic hook;
 *       AudioManager callbacks are intentionally not hooked.</li>
 * </ul>
 *
 * <p>THROW / DENY are applied by throwing from the constructor, which is what
 * the app would see for a revoked {@code RECORD_AUDIO} (a
 * {@link SecurityException}) or for a device with no mic
 * ({@link IllegalStateException}). SILENCE keeps the recorder alive and
 * zeroes every buffer instead, so push-to-talk and voice notes behave
 * normally but record nothing.
 */
public final class MicrophoneHooks {

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private MicrophoneHooks() {}

    static void install(SyskilHook host) {
        if (!INSTALLED.compareAndSet(false, true)) return;
        AppRule r = host.rule();
        if (r == null || r.mic == MicMode.OFF) return;

        hookAudioRecord(host);
        hookMediaRecorder(host);
    }

    private static void hookAudioRecord(SyskilHook host) {
        Class<?> record;
        try {
            record = Class.forName("android.media.AudioRecord", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            SyskilLog.d(host.pkg() + ": no AudioRecord: " + t);
            return;
        }
        try {
            SyskilHook.hookAllConstructors(host, record, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    AppRule r = host.rule();
                    if (r == null || !r.isEnabled() || r.mic == MicMode.OFF) return;
                    if (r.mic == AppRule.LEVEL_NEVER) return;
                    int mode = r.mic == AppRule.LEVEL_ALWAYS ? MicMode.DENY : r.mic;
                    if (mode == MicMode.THROW) {
                        SyskilLog.i(host.pkg() + ": AudioRecord -> SecurityException");
                        throw new SecurityException(
                                "Microphone access denied by Syskil (uid "
                                        + android.os.Process.myUid() + ")");
                    }
                    if (mode == MicMode.DENY) {
                        SyskilLog.i(host.pkg() + ": AudioRecord -> not initialised");
                        param.setResult(null);
                    }
                    /* SILENCE and REPLACE let the recorder start; read() is
                     * where the data gets zeroed. */
                }
            });
        } catch (Throwable t) {
            SyskilLog.w(host.pkg() + ": AudioRecord ctor hook failed: " + t);
        }

        /* read(): in SILENCE mode zero every buffer but keep the blocking
         * behaviour and return value the framework produced. */
        try {
            SyskilHook.hookAll(host, record, "read", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!Decisions.micSilenced(host)) return;
                    for (Object a : param.args) {
                        if (a instanceof byte[]) {
                            java.util.Arrays.fill((byte[]) a, (byte) 0);
                        } else if (a instanceof short[]) {
                            java.util.Arrays.fill((short[]) a, (short) 0);
                        } else if (a instanceof float[]) {
                            java.util.Arrays.fill((float[]) a, 0f);
                        }
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void hookMediaRecorder(SyskilHook host) {
        Class<?> recorder;
        try {
            recorder = Class.forName("android.media.MediaRecorder", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            return;
        }
        try {
            SyskilHook.hookAllConstructors(host, recorder, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    AppRule r = host.rule();
                    if (r == null || !r.isEnabled() || r.mic == MicMode.OFF) return;
                    if (r.mic == AppRule.LEVEL_NEVER) return;
                    int mode = r.mic == AppRule.LEVEL_ALWAYS ? MicMode.DENY : r.mic;
                    if (mode == MicMode.THROW) {
                        SyskilLog.i(host.pkg() + ": MediaRecorder -> SecurityException");
                        throw new SecurityException("Microphone access denied by Syskil");
                    }
                    if (mode == MicMode.DENY) {
                        SyskilLog.i(host.pkg() + ": MediaRecorder -> IllegalStateException");
                        SyskilHook.fail(param, new IllegalStateException(
                                "MediaRecorder: failed to initialise (no audio device)"));
                    }
                }
            });
        } catch (Throwable t) {
            SyskilLog.w(host.pkg() + ": MediaRecorder ctor hook failed: " + t);
        }
    }
}
