package io.syskil.core;

/**
 * IP classification used by network rules, in pure Java so it runs both in the
 * manager (preview / tests) and inside target processes (hook hot path).
 */
public final class IP {

    private IP() {}

    /** True for a dotted-quad literal; does not validate each octet range. */
    public static boolean isV4(String h) {
        if (h == null) return false;
        int dots = 0;
        boolean digit = false;
        for (int i = 0; i < h.length(); i++) {
            char c = h.charAt(i);
            if (c == '.') {
                if (!digit) return false;
                dots++;
                digit = false;
            } else if (c >= '0' && c <= '9') {
                digit = true;
            } else {
                return false;
            }
        }
        return dots == 3 && digit;
    }

    /** True for a compressed or full IPv6 literal (not a bracketed one). */
    public static boolean isV6(String h) {
        if (h == null || h.indexOf(':') < 0) return false;
        // Rule out host:port and "[..]" forms, and allow only hex/:/./%.
        int colons = 0;
        for (int i = 0; i < h.length(); i++) {
            char c = h.charAt(i);
            if (c == ':') {
                colons++;
            } else if (c == '%') {
                break; // scope id, e.g. fe80::1%wlan0
            } else if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F') || c == '.')) {
                return false;
            }
        }
        return colons >= 2;
    }

    public static boolean isLoopback(String h) {
        if (h == null) return false;
        if ("localhost".equalsIgnoreCase(h)) return true;
        if (isV4(h)) {
            return h.startsWith("127.");
        }
        if (isV6(h)) {
            String s = h;
            int pct = s.indexOf('%');
            if (pct >= 0) s = s.substring(0, pct);
            return s.equals("::1") || s.equals("0:0:0:0:0:0:0:1");
        }
        return false;
    }

    /**
     * True for RFC1918, CGNAT, link-local, ULA and ".local"/single-label
     * mDNS-ish names - everything a "LAN only" rule should still allow.
     */
    public static boolean isPrivate(String h) {
        if (h == null) return false;
        if (isLoopback(h)) return true;
        if (isV4(h)) {
            int[] o = octets(h);
            if (o == null) return false;
            return o[0] == 10
                    || (o[0] == 172 && (o[1] & 0xF0) == 16)
                    || (o[0] == 192 && o[1] == 168)
                    || (o[0] == 169 && o[1] == 254)
                    || (o[0] == 100 && (o[1] & 0xC0) == 64);
        }
        if (isV6(h)) {
            String s = h.toLowerCase(java.util.Locale.ROOT);
            int pct = s.indexOf('%');
            if (pct >= 0) s = s.substring(0, pct);
            if (s.equals("::1")) return true;
            if (s.startsWith("fe80") || s.startsWith("fc") || s.startsWith("fd")) return true;
            if (s.startsWith("::ffff:")) return isPrivate(s.substring(7));
            return false;
        }
        /* Host names only after the IP checks: "fd00::1" has no dot either,
         * and must not be mistaken for a single-label LAN name. */
        if (h.endsWith(".local") || h.endsWith(".lan") || h.indexOf('.') < 0) return true;
        return false;
    }

    private static int[] octets(String h) {
        String[] parts = h.split("\\.");
        if (parts.length != 4) return null;
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                out[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                return null;
            }
            if (out[i] < 0 || out[i] > 255) return null;
        }
        return out;
    }

    /** Normalizes a host string for comparisons (lower case, no scope). */
    public static String normalize(String h) {
        if (h == null) return null;
        int pct = h.indexOf('%');
        String s = pct >= 0 ? h.substring(0, pct) : h;
        return s.toLowerCase(java.util.Locale.ROOT);
    }
}
