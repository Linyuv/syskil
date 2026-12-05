package io.syskil.module;

import io.syskil.core.AppRule;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * Reads the rule for the current package out of the shared database.
 *
 * <p>The module runs in the target's process, with the target's uid, and has
 * no package access to Syskil. It reads the world-readable
 * {@code /data/local/tmp/syskil/rules.bin} (written by the manager through
 * root), parses it, and keeps only the row for this package. Results are
 * cached for a short window and invalidated when the file changes, so a
 * process that opens thousands of sockets does not re-read and re-parse for
 * each one.
 */
final class RuleReader {

    private static final long CACHE_MS = 1500L;

    private final String pkg;

    private final Object lock = new Object();
    private volatile AppRule cached;
    private volatile long cachedAt;
    private volatile long fileStamp = Long.MIN_VALUE;

    RuleReader(String pkg) {
        this.pkg = pkg;
    }

    /**
     * The live rule, or {@code null} when this app is not controlled.
     *
     * <p>Missing file: the manager was never configured, so allow. Corrupt
     * file: rules exist but cannot be trusted, so keep the last good rule or
     * deny - never silently open up.
     */
    AppRule rule() {
        AppRule c = cached;
        if (c != null && System.currentTimeMillis() - cachedAt < CACHE_MS) return c;
        synchronized (lock) {
            c = cached;
            if (c != null && System.currentTimeMillis() - cachedAt < CACHE_MS) return c;
            File f = io.syskil.core.RuleStore.moduleSideFile();
            long stamp = f.lastModified() * 31 + f.length();
            if (stamp != fileStamp) {
                fileStamp = stamp;
                AppRule loaded = load(f);
                if (loaded != c) SyskilLog.i(pkg + " rule: " + loaded);
                cached = loaded;
            }
            cachedAt = System.currentTimeMillis();
            return cached;
        }
    }

    private AppRule load(File f) {
        if (!f.exists()) return null;
        byte[] raw;
        try {
            raw = readAll(f);
        } catch (IOException e) {
            SyskilLog.w("cannot read " + f + ": " + e);
            return cached;
        }
        io.syskil.core.RuleSet rs = io.syskil.core.RuleSet.decode(raw);
        if (rs == null) {
            SyskilLog.w("corrupt rule database, keeping previous restrictions");
            return cached != null ? cached : AppRule.failClosed(pkg);
        }
        return rs.get(pkg);
    }

    private static byte[] readAll(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            long len = f.length();
            if (len <= 0 || len > 4L * 1024 * 1024) throw new IOException("bad size " + len);
            byte[] buf = new byte[(int) len];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            return buf;
        }
    }
}
