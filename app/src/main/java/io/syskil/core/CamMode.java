package io.syskil.core;

/**
 * Camera control modes.
 *
 * <p>Special in-memory levels come from {@code AppRule.LEVEL_*}: a schedule
 * can say "always denied" or "never denied", which is stronger than any
 * per-call mode. They do not survive serialization (a byte cannot hold them);
 * the module expands schedules into concrete modes per app at read time.
 *
 * <p>On-disk values are ordinals; never reorder the constants.
 */
public final class CamMode {
    /** Let the app use the camera normally. */
    public static final int OFF = 0;
    /** Camera opens, but every frame comes back black. */
    public static final int BLACK = 1;
    /** Every camera call silently fails (open returns, preview stays empty). */
    public static final int DENY = 2;
    /** Throw SecurityException, the way a revoked permission behaves. */
    public static final int THROW = 3;
    /** Feed a static replacement image instead of the sensor (needs root + asset). */
    public static final int REPLACE = 4;

    private CamMode() {}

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
            case BLACK: return "black";
            case DENY: return "deny";
            case THROW: return "throw";
            case REPLACE: return "replace";
            case AppRule.LEVEL_ALWAYS: return "always";
            default: return "never";
        }
    }

    /** Index into the user-visible label array in the manager. */
    public static int labelIndex(int m) {
        switch (m) {
            case OFF: return 0;
            case BLACK: return 1;
            case DENY: return 2;
            case THROW: return 3;
            case REPLACE: return 4;
            case AppRule.LEVEL_ALWAYS: return 5;
            default: return 6;
        }
    }
}
