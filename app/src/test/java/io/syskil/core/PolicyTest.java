package io.syskil.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Camera/mic/network decisions, pure and unit tested. */
public class PolicyTest {

    private static AppRule rule(int cam, int mic, int net, int flags) {
        return new AppRule("p", flags | AppRule.FLAG_ENABLED, cam, mic, net, 0, "", 0);
    }

    @Test
    public void noRuleMeansAllow() {
        assertEquals(CamMode.OFF, Policy.cameraStart(null));
        assertEquals(MicMode.OFF, Policy.micStart(null));
        assertFalse(Policy.netBlockedFor(null, "1.1.1.1"));
    }

    @Test
    public void killOnStartDeniesCamera() {
        AppRule r = rule(CamMode.BLACK, MicMode.SILENCE, NetMode.OFF, AppRule.FLAG_KILL_ON_START);
        assertEquals(CamMode.BLACK, Policy.cameraStart(r));
        assertEquals(MicMode.SILENCE, Policy.micStart(r));
    }

    @Test
    public void withoutKillOnStartCameraOpens() {
        AppRule r = rule(CamMode.BLACK, MicMode.SILENCE, NetMode.OFF, 0);
        assertEquals(CamMode.OFF, Policy.cameraStart(r));
    }

    @Test
    public void alwaysAndNeverOverrideModes() {
        AppRule always = rule(AppRule.LEVEL_ALWAYS, AppRule.LEVEL_ALWAYS, AppRule.LEVEL_ALWAYS, 0);
        assertEquals(CamMode.DENY, Policy.cameraStart(always));
        assertEquals(MicMode.DENY, Policy.micStart(always));
        assertTrue(Policy.netBlockedFor(always, "1.1.1.1"));
        assertTrue(Policy.dnsBlocked(always));

        AppRule never = rule(AppRule.LEVEL_NEVER, AppRule.LEVEL_NEVER, AppRule.LEVEL_NEVER,
                AppRule.FLAG_KILL_ON_START);
        assertEquals(CamMode.OFF, Policy.cameraStart(never));
        assertEquals(MicMode.OFF, Policy.micStart(never));
        assertFalse(Policy.netBlockedFor(never, "1.1.1.1"));
        assertFalse(Policy.dnsBlocked(never));
    }

    @Test
    public void blockModeBlocksEverything() {
        AppRule r = rule(CamMode.OFF, MicMode.OFF, NetMode.BLOCK, 0);
        assertTrue(Policy.netBlockedFor(r, "1.1.1.1"));
        assertTrue(Policy.netBlockedFor(r, null));
        assertTrue(Policy.dnsBlocked(r));
    }

    @Test
    public void lanModeAllowsPrivateOnly() {
        AppRule r = rule(CamMode.OFF, MicMode.OFF, NetMode.WHITELIST_LAN, 0);
        assertFalse(Policy.netBlockedFor(r, "192.168.1.10"));
        assertFalse(Policy.netBlockedFor(r, "10.0.0.1"));
        assertFalse(Policy.netBlockedFor(r, "127.0.0.1"));
        assertFalse(Policy.netBlockedFor(r, "nas.local"));
        assertTrue(Policy.netBlockedFor(r, "8.8.8.8"));
        assertTrue(Policy.netBlockedFor(r, "example.com"));
        assertFalse(Policy.dnsBlocked(r));
    }

    @Test
    public void localhostModeAllowsLoopbackOnly() {
        AppRule r = rule(CamMode.OFF, MicMode.OFF, NetMode.LOCALHOST, 0);
        assertFalse(Policy.netBlockedFor(r, "127.0.0.1"));
        assertFalse(Policy.netBlockedFor(r, "::1"));
        assertTrue(Policy.netBlockedFor(r, "192.168.1.10"));
        // bind/accept with no destination is inbound and must stay legal
        assertFalse(Policy.netBlockedFor(r, null));
    }

    @Test
    public void dnsOnlyBlocksResolverNotFlows() {
        AppRule r = rule(CamMode.OFF, MicMode.OFF, NetMode.DNS_ONLY, 0);
        assertTrue(Policy.dnsBlocked(r));
        assertFalse(Policy.netBlockedFor(r, "1.1.1.1"));
    }

    @Test
    public void blockDnsFlagWorksWithAnyNetMode() {
        AppRule r = rule(CamMode.OFF, MicMode.OFF, NetMode.OFF, AppRule.FLAG_BLOCK_DNS);
        assertTrue(Policy.dnsBlocked(r));
        assertFalse(Policy.netBlockedFor(r, "1.1.1.1"));
    }

    @Test
    public void disableRuleDisablesEverything() {
        AppRule r = rule(CamMode.DENY, MicMode.DENY, NetMode.BLOCK, AppRule.FLAG_KILL_ON_START)
                .withFlag(AppRule.FLAG_ENABLED, false);
        assertFalse(Policy.netBlockedFor(r, "1.1.1.1"));
        assertFalse(Policy.dnsBlocked(r));
        assertEquals(CamMode.OFF, Policy.cameraStart(r));
    }

    @Test
    public void privateRanges() {
        assertTrue(IP.isPrivate("172.16.0.1"));
        assertTrue(IP.isPrivate("172.31.255.255"));
        assertFalse(IP.isPrivate("172.32.0.1"));
        assertTrue(IP.isPrivate("169.254.1.1"));
        assertTrue(IP.isPrivate("100.64.0.1"));
        assertTrue(IP.isPrivate("fd00::1"));
        assertTrue(IP.isPrivate("fe80::1%wlan0"));
        assertFalse(IP.isPrivate("2606:4700::1111"));
    }

    @Test
    public void ipClassification() {
        assertTrue(IP.isV4("192.168.0.1"));
        assertFalse(IP.isV4("192.168.0"));
        assertFalse(IP.isV4("example.com"));
        assertTrue(IP.isV6("2001:db8::1"));
        assertTrue(IP.isV6("::1"));
        assertFalse(IP.isV6("localhost"));
        assertTrue(IP.isLoopback("localhost"));
        assertTrue(IP.isLoopback("127.0.0.5"));
        assertFalse(IP.isLoopback("127.0.0.1.example.com"));
    }
}
