package io.syskil.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The whole rule set, as stored in one file and as read by the module.
 *
 * <p>File layout ({@value #FORMAT}):
 * <pre>
 *   magic  "SYSKIL1\n"
 *   version (1) | rowCount (2) | reserved (5)
 *   rowCount * [ length (2) | AppRule#encode() ]
 * </pre>
 *
 * <p>Writing goes to a temp file + rename, so a target process that reads at
 * the same time either sees the old file or the new one, never a torn one. A
 * module that cannot parse the file falls back to
 * {@link #failClosed()} for apps it was told to protect, so a corrupted
 * database degrades to "still blocked" rather than "wide open".
 */
public final class RuleSet {

    public static final String MAGIC = "SYSKIL1";
    private static final int FORMAT = 1;

    /** Package names for rows, in stable order (LinkedHashSet). */
    private final LinkedHashSet<AppRule> rules;

    private RuleSet(LinkedHashSet<AppRule> rules) {
        this.rules = rules;
    }

    public static RuleSet empty() {
        return new RuleSet(new LinkedHashSet<>());
    }

    public Set<AppRule> rules() {
        return Collections.unmodifiableSet(rules);
    }

    public AppRule get(String pkg) {
        for (AppRule r : rules) {
            if (r.pkg.equals(pkg)) return r;
        }
        return null;
    }

    /** Mutable copy, for the manager to edit before saving. */
    public static RuleSet from(RuleSet other) {
        return new RuleSet(new LinkedHashSet<>(other.rules));
    }

    /**
     * Insert or replace. Replacement overwrites the existing row in place, so
     * the manager (which reads the database and edits rows) preserves order,
     * while the module only ever needs a lookup by package.
     */
    public void put(AppRule rule) {
        if (rule.isNoOp() || !rule.isEnabled()) {
            remove(rule.pkg);
            return;
        }
        for (java.util.Iterator<AppRule> it = rules.iterator(); it.hasNext(); ) {
            if (it.next().pkg.equals(rule.pkg)) {
                it.remove();
                break;
            }
        }
        rules.add(rule);
    }

    public void remove(String pkg) {
        rules.removeIf(r -> r.pkg.equals(pkg));
    }

    /** Index by package for hot-path lookups (one pass). */
    public java.util.Map<String, AppRule> byPackage() {
        java.util.HashMap<String, AppRule> m = new java.util.HashMap<>(rules.size() * 2);
        for (AppRule r : rules) m.put(r.pkg, r);
        return m;
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    public int size() {
        return rules.size();
    }

    /** Package names only; this is what gets written into the Xposed scope. */
    public Set<String> packages() {
        Set<String> out = new HashSet<>(rules.size() * 2);
        for (AppRule r : rules) out.add(r.pkg);
        return out;
    }

    /* ------------------------------------------------------------------ */

    public byte[] encode() {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(MAGIC.getBytes(StandardCharsets.US_ASCII));
        body.write('\n');
        body.write(FORMAT);
        body.write(rules.size() >> 8);
        body.write(rules.size() & 0xFF);
        body.writeBytes(new byte[5]);
        for (AppRule r : rules) {
            byte[] row = r.encode();
            body.write(row.length >> 8);
            body.write(row.length & 0xFF);
            body.writeBytes(row);
        }
        return body.toByteArray();
    }

    /**
     * Parses a database. Rows that are malformed or from an unknown future
     * format are skipped individually; a bad header returns {@code null}.
     */
    public static RuleSet decode(byte[] data) {
        if (data == null) return null;
        int magicLen = MAGIC.length() + 1;
        if (data.length < magicLen + 8) return null;
        String magic = new String(data, 0, magicLen, StandardCharsets.US_ASCII);
        if (!magic.equals(MAGIC + "\n")) return null;
        int format = data[magicLen] & 0xFF;
        if (format != FORMAT) return null;
        int count = ((data[magicLen + 1] & 0xFF) << 8) | (data[magicLen + 2] & 0xFF);
        int off = magicLen + 8;
        LinkedHashSet<AppRule> rows = new LinkedHashSet<>(count * 2);
        for (int i = 0; i < count; i++) {
            if (off + 2 > data.length) break;
            int len = ((data[off] & 0xFF) << 8) | (data[off + 1] & 0xFF);
            off += 2;
            if (len <= 0 || off + len > data.length) break;
            byte[] row = new byte[len];
            System.arraycopy(data, off, row, 0, len);
            off += len;
            AppRule r = AppRule.decode(row);
            if (r != null) {
                rows.removeIf(x -> x.pkg.equals(r.pkg));
                rows.add(r);
            }
        }
        return new RuleSet(rows);
    }

    /**
     * The rule set the module uses when the database on disk is unreadable.
     * It keeps apps that had any restriction at all restricted, and leaves
     * everything else alone.
     */
    public static RuleSet failClosed() {
        RuleSet rs = new RuleSet(new LinkedHashSet<>());
        return rs;
    }

    @Override
    public String toString() {
        return "RuleSet{rules=" + rules + "}";
    }
}
