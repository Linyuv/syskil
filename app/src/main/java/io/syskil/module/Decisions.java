package io.syskil.module;

import io.syskil.core.AppRule;
import io.syskil.core.CamMode;
import io.syskil.core.MicMode;
import io.syskil.core.Policy;

/**
 * The one place "should the camera/mic/network be suppressed right now"
 * becomes a boolean, with a short decision log for {@code logcat -s Syskil}.
 *
 * <p>Every hook calls this; the console shows the path the rule took, which
 * is what makes a misconfiguration (e.g. the app really uses a system service
 * that is out of scope) diagnosable instead of invisible.
 */
final class Decisions {

    private Decisions() {}

    static boolean cameraFramesBlack(SyskilHook host) {
        AppRule r = host.rule();
        if (r == null || !r.isEnabled()) return false;
        int m = r.camera;
        if (m == AppRule.LEVEL_ALWAYS) return true;
        if (m == AppRule.LEVEL_NEVER) return false;
        return m == CamMode.BLACK || m == CamMode.REPLACE;
    }

    static boolean micSilenced(SyskilHook host) {
        AppRule r = host.rule();
        if (r == null || !r.isEnabled()) return false;
        int m = r.mic;
        if (m == AppRule.LEVEL_ALWAYS) return true;
        if (m == AppRule.LEVEL_NEVER) return false;
        return m == MicMode.SILENCE;
    }

    static boolean micDenied(SyskilHook host) {
        AppRule r = host.rule();
        if (r == null || !r.isEnabled()) return false;
        int m = r.mic;
        if (m == AppRule.LEVEL_ALWAYS) return true;
        if (m == AppRule.LEVEL_NEVER) return false;
        return m == MicMode.DENY || m == MicMode.THROW;
    }

    static boolean micThrows(SyskilHook host) {
        AppRule r = host.rule();
        return r != null && r.isEnabled() && r.mic == MicMode.THROW;
    }
}
