package io.syskil.core;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Root-app hardening: the rule model side of the delegation guard. */
public class RootGuardTest {

    @Test
    public void rootFlagsSurviveSerialization() {
        AppRule r = AppRule.defaults("com.root.target", 1L)
                .withFlag(AppRule.FLAG_BLOCK_NET_AS_ROOT, true)
                .withFlag(AppRule.FLAG_HIDE_SU, true);
        AppRule back = AppRule.decode(r.encode());
        assertTrue(back.has(AppRule.FLAG_BLOCK_NET_AS_ROOT));
        assertTrue(back.has(AppRule.FLAG_HIDE_SU));
    }

    @Test
    public void rootOnlyRuleIsNotNoOp() {
        AppRule r = new AppRule("p", AppRule.FLAG_ENABLED | AppRule.FLAG_HIDE_SU,
                CamMode.OFF, MicMode.OFF, NetMode.OFF, 0, "", 0);
        assertFalse(r.isNoOp());
        assertTrue(r.has(AppRule.FLAG_HIDE_SU));
    }

    @Test
    public void disabledRuleDoesNotReportFlags() {
        AppRule r = AppRule.defaults("p", 0)
                .withFlag(AppRule.FLAG_HIDE_SU, true)
                .withFlag(AppRule.FLAG_ENABLED, false);
        assertFalse(r.has(AppRule.FLAG_HIDE_SU));
    }

    @Test
    public void oldDatabasesWithoutRootFlagsStillDecode() {
        AppRule old = new AppRule("p", AppRule.FLAG_ENABLED | AppRule.FLAG_KILL_ON_START,
                CamMode.BLACK, MicMode.SILENCE, NetMode.BLOCK, 1, "", 5L);
        AppRule back = AppRule.decode(old.encode());
        assertFalse(back.has(AppRule.FLAG_HIDE_SU));
        assertTrue(back.has(AppRule.FLAG_KILL_ON_START));
    }
}
