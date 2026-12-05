package io.syskil.core;

/**
 * Pure decision functions: rule + probe in, decision out. Hooks stay thin and
 * route every decision through here so the behaviour is testable without a
 * device.
 *
 * <p>All levels are resolved here: {@link AppRule#LEVEL_ALWAYS} hard-denies and
 * {@link AppRule#LEVEL_NEVER} hard-allows, before the per-call mode is looked
 * at.
 */
public final class Policy {

    private Policy() {}

    /* ------------------------------------------------------------------ */
    /* Camera                                                              */
    /* ------------------------------------------------------------------ */

    /**
     * What the first camera open in this process should do.
     *
     * <ul>
     *   <li>{@code KILL_ON_START} + any camera mode other than OFF -> deny the
     *       camera from the very first frame (a camera that was never opened
     *       never shows the green indicator, and no preview frame is ever
     *       posted to the app or to the system).</li>
     *   <li>Without {@code KILL_ON_START} the camera is allowed to open and the
     *       frame callback returns black (BLACK) or replacement frames
     *       (REPLACE), which keeps apps that demand a camera alive.</li>
     * </ul>
     */
    public static int cameraStart(AppRule r) {
        if (r == null || !r.isEnabled()) return CamMode.OFF;
        if (r.camera == CamMode.OFF) return CamMode.OFF;
        if (r.camera == AppRule.LEVEL_NEVER) return CamMode.OFF;
        if (r.camera == AppRule.LEVEL_ALWAYS) return CamMode.DENY;
        if (!r.has(AppRule.FLAG_KILL_ON_START)) return CamMode.OFF;
        return r.camera;
    }

    /** What the first AudioRecord in this process should do. */
    public static int micStart(AppRule r) {
        if (r == null || !r.isEnabled()) return MicMode.OFF;
        if (r.mic == MicMode.OFF) return MicMode.OFF;
        if (r.mic == AppRule.LEVEL_NEVER) return MicMode.OFF;
        if (r.mic == AppRule.LEVEL_ALWAYS) return MicMode.DENY;
        if (!r.has(AppRule.FLAG_KILL_ON_START)) return MicMode.OFF;
        return r.mic;
    }

    /** What the first AudioTrack/MediaPlayer in this process should do. */
    public static boolean outputBlocked(AppRule r) {
        return r != null && r.has(AppRule.FLAG_BLOCK_OUTPUT);
    }

    /** AudioPlaybackCaptureConfiguration / AudioRecord can be clamped to silence. */
    public static int micLevel(AppRule r) {
        if (r == null || !r.isEnabled()) return MicMode.OFF;
        if (r.mic == AppRule.LEVEL_NEVER) return MicMode.OFF;
        if (r.mic == AppRule.LEVEL_ALWAYS) return MicMode.DENY;
        return r.mic;
    }

    /* ------------------------------------------------------------------ */
    /* Network                                                             */
    /* ------------------------------------------------------------------ */

    public static boolean netBlockedFor(AppRule r, String host) {
        if (r == null || !r.isEnabled()) return false;
        int mode = r.net;
        if (mode == AppRule.LEVEL_NEVER) return false;
        if (mode == AppRule.LEVEL_ALWAYS) return true;
        if (!NetMode.restricts(mode)) return false;
        switch (mode) {
            case NetMode.BLOCK:
                return true;
            case NetMode.DNS_ONLY:
                /* DNS-only means literal-IP flows survive; host is the
                 * resolver for a DNS lookup, which is handled separately by
                 * {@link #dnsBlocked}. At the socket layer a name is already
                 * resolved, so every flow is an established flow. */
                return false;
            case NetMode.WHITELIST_LAN:
                return !IP.isPrivate(host);
            case NetMode.LOCALHOST:
                /* null host is a bind/listen/accept with no destination;
                 * inbound is allowed so local servers keep working. */
                return host != null && !IP.isLoopback(host);
            default:
                return false;
        }
    }

    /** True when DNS resolution must be refused outright. */
    public static boolean dnsBlocked(AppRule r) {
        if (r == null || !r.isEnabled()) return false;
        if (r.net == AppRule.LEVEL_ALWAYS) return true;
        if (r.net == AppRule.LEVEL_NEVER) return false;
        if (r.net == NetMode.DNS_ONLY || r.net == NetMode.BLOCK) return true;
        return r.has(AppRule.FLAG_BLOCK_DNS);
    }

    /** WebView page loads (Java side). */
    public static boolean webviewBlocked(AppRule r) {
        if (r == null || !r.isEnabled()) return false;
        if (r.net == AppRule.LEVEL_ALWAYS) return true;
        return r.has(AppRule.FLAG_BLOCK_WEBVIEW) || r.net == NetMode.BLOCK;
    }
}
