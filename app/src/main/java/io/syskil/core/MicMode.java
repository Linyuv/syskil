package io.syskil.core;

/**
 * Microphone control modes. See {@link CamMode} for the mode style and the
 * special {@code LEVEL_*} in-memory values. On-disk values are ordinals; never
 * reorder.
 */
public final class MicMode {
    /** Let the app record normally. */
    public static final int OFF = 0;
    /** Recorders open, every buffer read yields silence. */
    public static final int SILENCE = 1;
    /** Every recorder call silently fails. */
    public static final int DENY = 2;
    /** Throw SecurityException on recorder construction. */
    public static final int THROW = 3;
    /** Feed a replacement WAV (root + asset) instead of the mic. */
    public static final int REPLACE = 4;

    private MicMode() {}

    public static boolean isValid(int m) {
        return (m >= OFF && m <= REPLACE)
            || m == AppRule.LEVEL_ALWAYS
            || m == AppRule.LEVEL_NEVER;
    }

    public static int fromByte(byte b) {
        int v = b & 0xFF;
        return isValid(v) ? v : OFF;
    }

    public static String name(int m) {
        switch (m) {
            case OFF: return "off";
            case SILENCE: return "silence";
            case DENY: return "deny";
            case THROW: return "throw";
            case REPLACE: return "replace";
            case AppRule.LEVEL_ALWAYS: return "always";
            default: return "never";
        }
    }

    public static int labelIndex(int m) {
        switch (m) {
            case OFF: return 0;
            case SILENCE: return 1;
            case DENY: return 2;
            case THROW: return 3;
            case REPLACE: return 4;
            case AppRule.LEVEL_ALWAYS: return 5;
            default: return 6;
        }
    }
}
