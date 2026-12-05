package io.syskil.app;

import io.syskil.core.AppRule;
import io.syskil.core.NetMode;
import io.syskil.core.RuleSet;
import io.syskil.core.RuleStore;
import io.syskil.core.Shell;

/**
 * The manager's view of the rule database: load, edit, save.
 *
 * <p>The database is shared with every target process (see
 * {@link RuleStore}), so every save also rewrites the Xposed scope and
 * writes the new file in one root transaction. Nothing here reads or writes
 * private app data: the file is the whole truth, which makes "reset" a plain
 * delete.
 */
public final class RuleRepository {

    public interface Listener {
        void onSaved(RuleSet rules, boolean rootOk, String error);
    }

    public static final class Offline extends RuntimeException {
        public Offline(String msg) {
            super(msg);
        }
    }

    private final Shell shell;
    private RuleSet cache;

    public RuleRepository(Shell shell) {
        this.shell = shell;
    }

    /** Loads the database from the device; empty when it does not exist yet. */
    public RuleSet load() throws Exception {
        if (cache != null) return cache;
        byte[] raw = shell.cat(RuleStore.FILE);
        RuleSet rs = raw == null ? RuleSet.empty() : RuleSet.decode(raw);
        if (rs == null) throw new Offline("rule database is corrupt");
        cache = rs;
        return rs;
    }

    /** Re-reads from disk (pull to refresh, or after an external change). */
    public RuleSet reload() throws Exception {
        cache = null;
        return load();
    }

    /** Kept for callers that mutate then save. */
    public RuleSet current() {
        return cache == null ? RuleSet.empty() : cache;
    }

    /**
     * Writes {@code rules} atomically and updates the scope.
     *
     * @return false when root is unavailable or the write failed; the error
     *         text is available through the exception-free string result
     */
    public String save(RuleSet rules) {
        byte[] payload = rules.encode();
        String script = RuleStore.installScript(payload, rules.packages());
        try {
            Shell.Result r = shell.exec(script);
            if (!r.ok()) {
                return "保存失败：" + r.err.trim();
            }
            cache = rules;
            return null;
        } catch (Exception e) {
            return "保存失败：" + e.getMessage();
        }
    }

    /** Deletes the shared database, i.e. "control nothing". */
    public String clear() {
        String script = "rm -f " + RuleStore.FILE + " " + RuleStore.SCOPE_FILE + "\n";
        try {
            Shell.Result r = shell.exec(script);
            cache = RuleSet.empty();
            return r.ok() ? null : "清除失败：" + r.err.trim();
        } catch (Exception e) {
            return "清除失败：" + e.getMessage();
        }
    }

    /** Approximate: a rule is "active" when it restricts anything at all. */
    public static boolean restricts(AppRule r) {
        if (r == null || !r.isEnabled()) return false;
        return r.camera != 0 || r.mic != 0 || NetMode.restricts(r.net)
                || r.has(AppRule.FLAG_KILL_ON_START) || r.has(AppRule.FLAG_BLOCK_OUTPUT)
                || r.has(AppRule.FLAG_BLOCK_WEBVIEW);
    }

    /* ------------------------------------------------------------------ */

    /**
     * The Xposed scope the manager should declare: every app with a rule
     * plus the boot packages. LSPosed applies the scope only on reboot or on
     * the manual "apply" action in its manager, so the UI tells the user
     * which is needed.
     */
    public static java.util.Set<String> scopeFor(RuleSet rules) {
        java.util.Set<String> s = new java.util.LinkedHashSet<>();
        s.add("android");
        s.add("io.syskil");
        s.addAll(rules.packages());
        return s;
    }
}
