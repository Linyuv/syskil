package io.syskil.core;

/**
 * Network control modes. On-disk values are ordinals; never reorder.
 *
 * <p>Blocking happens inside the target process at connect time, so this is a
 * policy layer, not a firewall: an app that speaks TCP from its own native
 * code (e.g. a bundled curl) is not fully covered. Combine with the root
 * rules in {@code RootManager} if the app fights back.
 */
public final class NetMode {
    /** Allow all network access. */
    public static final int OFF = 0;
    /** Deny every outbound flow in this process. */
    public static final int BLOCK = 1;
    /** Loopback and RFC1918/LAN ranges stay reachable. */
    public static final int WHITELIST_LAN = 2;
    /** Only loopback (127.0.0.0/8, ::1) stays reachable. */
    public static final int LOCALHOST = 3;
    /** Deny DNS lookups only; flows to literals keep working. */
    public static final int DNS_ONLY = 4;

    private NetMode() {}

    public static boolean isValid(int m) {
        return (m >= OFF && m <= DNS_ONLY)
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
            case BLOCK: return "block";
            case WHITELIST_LAN: return "lan";
            case LOCALHOST: return "localhost";
            case DNS_ONLY: return "dns";
            case AppRule.LEVEL_ALWAYS: return "always";
            default: return "never";
        }
    }

    public static int labelIndex(int m) {
        switch (m) {
            case OFF: return 0;
            case BLOCK: return 1;
            case WHITELIST_LAN: return 2;
            case LOCALHOST: return 3;
            case DNS_ONLY: return 4;
            case AppRule.LEVEL_ALWAYS: return 5;
            default: return 6;
        }
    }

    /** True when this mode denies at least one kind of address. */
    public static boolean restricts(int m) {
        return m == BLOCK || m == WHITELIST_LAN || m == LOCALHOST || m == DNS_ONLY
            || m == AppRule.LEVEL_ALWAYS;
    }
}
