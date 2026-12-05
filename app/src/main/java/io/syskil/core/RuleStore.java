package io.syskil.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Set;

/**
 * Where the rule database lives and how the manager writes it.
 *
 * <h2>Why this path</h2>
 * The Xposed module runs <em>inside every target app process</em>, with that
 * app's uid. It cannot read Syskil's private files, and a ContentProvider
 * would mean a binder round-trip into the very process being sandboxed. So
 * the database lives in one world-readable file:
 *
 * <pre>
 *   /data/local/tmp/syskil/rules.bin
 * </pre>
 *
 * <p>{@code /data/local/tmp} is {@code 0771 root:shell}, so an app can only
 * use it through {@code su}. The manager writes through root; the module reads
 * the {@code 0644} file with no privileges. Writes are atomic (write
 * {@code rules.bin.new}, then {@code mv}), so a target reading at the same
 * instant sees the old or the new database, never a half-written one.
 *
 * <p>Permissions are deliberately {@code 0644}: any app can read the rules
 * (package names the user already sees), but only root can write them. The
 * payload is base64-encoded on the root command line, so the write never
 * depends on how the {@code su} implementation handles stdin.
 */
public final class RuleStore {

    public static final String DIR = "/data/local/tmp/syskil";
    public static final String FILE = DIR + "/rules.bin";
    public static final String SCOPE_FILE = DIR + "/scope.list";

    private RuleStore() {}

    /** The file the module reads from inside a target process. */
    public static File moduleSideFile() {
        return new File(FILE);
    }

    /**
     * Shell script (run as root) that atomically installs {@code payload} as
     * the rule database and {@code scope} as the active scope list.
     */
    public static String installScript(byte[] payload, Set<String> scope) {
        String b64 = Base64.getEncoder().encodeToString(payload);
        String scopeText = String.join("\n", scope) + "\n";
        StringBuilder sb = new StringBuilder();
        sb.append("set -e\n");
        sb.append("mkdir -p ").append(DIR).append('\n');
        sb.append("umask 077\n");
        sb.append("echo ").append(quote(b64)).append(" | base64 -d > ").append(FILE).append(".new\n");
        sb.append("trap 'rm -f ").append(FILE).append(".new' EXIT\n");
        sb.append("chmod 0644 ").append(FILE).append(".new\n");
        sb.append("mv -f ").append(FILE).append(".new ").append(FILE).append('\n');
        sb.append("printf %s ").append(quote(scopeText)).append(" > ").append(SCOPE_FILE).append(".new\n");
        sb.append("chmod 0644 ").append(SCOPE_FILE).append(".new\n");
        sb.append("mv -f ").append(SCOPE_FILE).append(".new ").append(SCOPE_FILE).append('\n');
        sb.append("umask 022\n");
        sb.append("wc -c < ").append(FILE).append('\n');
        return sb.toString();
    }

    /** Quotes a string for /system/bin/sh. */
    public static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** Reads back the installed database size for logging; not used for logic. */
    public static byte[] decodeBase64(String s) {
        try {
            return Base64.getDecoder().decode(s.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static String utf8(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }
}
