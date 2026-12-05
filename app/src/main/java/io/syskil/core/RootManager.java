package io.syskil.core;

/**
 * Optional root-only enforcement, for the cases the in-process Xposed hooks
 * cannot reach for certain target apps (for example an app whose networking
 * is mostly native). This does not read or modify system files; the
 * iptables rules use {@code owner}, which takes plain numeric arguments.
 */
public final class RootManager {
    private RootManager() {}

    /** Run through the device's {@code su} (Magisk / KernelSU / APatch). */
    public static final String SU = "su";

    public static String iptablesBlock(int uid) {
        return "iptables -w 2 -I OUTPUT -m owner --uid-owner " + uid + " -j REJECT || true\n"
             + "ip6tables -w 2 -I OUTPUT -m owner --uid-owner " + uid + " -j REJECT || true\n";
    }

    public static String iptablesUnblock(int uid) {
        return "iptables -w 2 -D OUTPUT -m owner --uid-owner " + uid + " -j REJECT || true\n"
             + "ip6tables -w 2 -D OUTPUT -m owner --uid-owner " + uid + " -j REJECT || true\n";
    }
}
