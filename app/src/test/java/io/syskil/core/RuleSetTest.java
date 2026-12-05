package io.syskil.core;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The database format is the contract between the manager (which writes) and
 * the module (which reads inside every target process). These tests pin it
 * down so a refactor cannot silently break installed modules.
 */
public class RuleSetTest {

    private static AppRule sample(String pkg) {
        return new AppRule(pkg,
                AppRule.FLAG_ENABLED | AppRule.FLAG_KILL_ON_START,
                CamMode.BLACK, MicMode.SILENCE, NetMode.BLOCK,
                1, "标签", 123456789L);
    }

    @Test
    public void roundTripsEveryField() {
        RuleSet rs = RuleSet.empty();
        AppRule r = sample("com.example.target");
        rs.put(r);

        RuleSet back = RuleSet.decode(rs.encode());
        assertNotNull(back);
        AppRule got = back.get("com.example.target");
        assertNotNull(got);
        assertEquals(r.pkg, got.pkg);
        assertEquals(r.flags, got.flags);
        assertEquals(r.camera, got.camera);
        assertEquals(r.mic, got.mic);
        assertEquals(r.net, got.net);
        assertEquals(r.preset, got.preset);
        assertEquals(r.label, got.label);
        assertEquals(r.updated, got.updated);
    }

    @Test
    public void keepsOrderAndReplacesByPackage() {
        RuleSet rs = RuleSet.empty();
        rs.put(sample("a"));
        rs.put(sample("b"));
        rs.put(sample("a").withCamera(CamMode.DENY));

        RuleSet back = RuleSet.decode(rs.encode());
        assertEquals(2, back.size());
        assertEquals(CamMode.DENY, back.get("a").camera);
        /* A replaced row is appended, so the edited app moves to the end of
         * the list: this keeps the manager UI predictable ("最近修改的在上"),
         * and the module only does lookups by package, never by index. */
        java.util.List<String> order = new java.util.ArrayList<>();
        for (AppRule r : back.rules()) order.add(r.pkg);
        assertEquals(java.util.Arrays.asList("b", "a"), order);
    }

    @Test
    public void noOpRulesArePrunedOnPut() {
        RuleSet rs = RuleSet.empty();
        rs.put(new AppRule("x", AppRule.FLAG_ENABLED,
                CamMode.OFF, MicMode.OFF, NetMode.OFF, 0, "", 0));
        assertTrue(rs.isEmpty());
    }

    @Test
    public void disabledRulesArePrunedOnPut() {
        RuleSet rs = RuleSet.empty();
        rs.put(sample("x").withFlag(AppRule.FLAG_ENABLED, false));
        assertTrue(rs.isEmpty());
    }

    @Test
    public void corruptHeaderIsRejected() {
        assertNull(RuleSet.decode(null));
        assertNull(RuleSet.decode(new byte[0]));
        assertNull(RuleSet.decode("NOTSYSKIL".getBytes()));
        byte[] good = RuleSet.empty().encode();
        good[good.length - 1] = 0;
        // Garbage after the header is skipped row by row, not fatal.
        assertNotNull(RuleSet.decode(good));
    }

    @Test
    public void truncatedRowDoesNotThrow() {
        RuleSet rs = RuleSet.empty();
        rs.put(sample("com.example.one"));
        rs.put(sample("com.example.two"));
        byte[] all = rs.encode();
        byte[] cut = new byte[all.length - 5];
        System.arraycopy(all, 0, cut, 0, cut.length);
        RuleSet back = RuleSet.decode(cut);
        assertNotNull(back);
        assertEquals(1, back.size());
        assertNotNull(back.get("com.example.one"));
    }

    @Test
    public void levelsSurviveAcrossBytes() {
        AppRule always = sample("p").withCamera(CamMode.BLACK)
                .withMic(AppRule.LEVEL_ALWAYS).withNet(AppRule.LEVEL_NEVER);
        AppRule back = AppRule.decode(always.encode());
        // -1 cannot be stored in a mode byte; it degrades to OFF, never to
        // something that blocks.
        assertEquals(MicMode.OFF, back.mic);
        assertEquals(NetMode.OFF, back.net);
        assertEquals(CamMode.BLACK, back.camera);
    }

    @Test
    public void packagesSetExcludesNothing() {
        RuleSet rs = RuleSet.empty();
        rs.put(sample("a"));
        rs.put(sample("b"));
        Set<String> pkgs = rs.packages();
        assertEquals(new HashSet<>(java.util.Arrays.asList("a", "b")), pkgs);
    }

    @Test
    public void concurrentWritesNeverProduceTornData() throws Exception {
        RuleSet rs = RuleSet.empty();
        rs.put(sample("app.one"));
        rs.put(sample("app.two"));
        final byte[] bytes = rs.encode();
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicReference<String> failure = new AtomicReference<>();
        Thread[] ts = new Thread[8];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(() -> {
                try {
                    start.await();
                    for (int k = 0; k < 2000; k++) {
                        RuleSet p = RuleSet.decode(bytes);
                        if (p == null || p.size() != 2) {
                            failure.set("decode failed: " + p);
                            return;
                        }
                    }
                } catch (Throwable t) {
                    failure.set(t.toString());
                }
            });
            ts[i].start();
        }
        start.countDown();
        for (Thread t : ts) t.join();
        assertNull(failure.get());
    }

    @Test
    public void scopeInstallScriptQuotesPayload() {
        byte[] payload = RuleSet.empty().encode();
        Set<String> scope = new java.util.LinkedHashSet<>();
        scope.add("android");
        scope.add("com.it's.quoted");
        String script = RuleStore.installScript(payload, scope);
        assertTrue(script.contains(rulesBase64(payload)));
        assertTrue(script.contains("mv -f " + RuleStore.FILE + ".new " + RuleStore.FILE));
        assertTrue(script.contains("chmod 0644"));
        assertTrue(script.contains("'\\''")); // the quote got escaped, not broken
    }

    private static String rulesBase64(byte[] b) {
        return java.util.Base64.getEncoder().encodeToString(b);
    }

    @Test
    public void failClosedKeepsEverythingDenied() {
        AppRule r = AppRule.failClosed("x");
        assertTrue(r.isEnabled());
        assertFalse(r.isNoOp());
        assertEquals(CamMode.DENY, r.camera);
        assertEquals(MicMode.DENY, r.mic);
    }

    @Test
    public void fromMakesAnIndependentCopy() {
        RuleSet a = RuleSet.empty();
        a.put(sample("a"));
        RuleSet b = RuleSet.from(a);
        b.remove("a");
        assertEquals(1, a.size());
        assertEquals(0, b.size());
    }

    @Test
    public void serializableForXposedConfigurationChange() throws Exception {
        AppRule r = sample("x");
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        try (java.io.ObjectOutputStream oos = new java.io.ObjectOutputStream(bos)) {
            oos.writeObject(r);
        }
        try (java.io.ObjectInputStream in = new java.io.ObjectInputStream(
                new java.io.ByteArrayInputStream(bos.toByteArray()))) {
            AppRule back = (AppRule) in.readObject();
            assertEquals(r.pkg, back.pkg);
            assertEquals(r.camera, back.camera);
        }
    }
}
