package io.syskil.module;

import io.syskil.core.AppRule;
import io.syskil.core.CamMode;
import io.syskil.core.MicMode;
import io.syskil.core.NetMode;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;

/**
 * Root-capable target support: a target with {@code su} does not run its
 * network from its own uid. It asks magiskd / ksu for a {@code sh -c
 * '<anything>'}, and that shell runs the request as root. The Java socket
 * hooks in {@link NetworkHooks} never see those bytes.
 *
 * <p>So a target that delegates is also hooked at the delegation point:
 * {@code ProcessBuilder.start()} / {@code startPipeline()} and
 * {@code Runtime.exec()}. When the command it launches would change the
 * policy Syskil set ("block network", "camera always off", ...), the launch
 * is replaced by {@code sh -c 'exit 1'} so the app takes its failure path,
 * and the decision is logged. No system file, no global firewall chain, no
 * sysctl is ever touched: a root app can always win locally, the goal is to
 * close the ordinary bypasses an app would try by default.
 */
public final class RootHooks {

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private RootHooks() {}

    static void install(SyskilHook host) {
        if (!INSTALLED.compareAndSet(false, true)) return;
        AppRule r = host.rule();
        if (r == null || r.isNoOp()) return;
        if (!needsRootGuard(r)) {
            SyskilLog.d(host.pkg() + ": no root delegation guard needed");
            return;
        }
        hookProcessBuilder(host);
        hookRuntimeExec(host);
    }

    /**
     * A rule needs the guard whenever it can be undone or side-stepped from a
     * root shell: network blocked, camera/mic force-denied or blackened
     * (a root app can otherwise "svc camera enable"), or the user asked for
     * su itself to be hidden.
     */
    static boolean needsRootGuard(AppRule r) {
        return NetMode.restricts(r.net)
                || r.has(AppRule.FLAG_BLOCK_DNS)
                || r.camera == AppRule.LEVEL_ALWAYS
                || r.mic == AppRule.LEVEL_ALWAYS
                || r.has(AppRule.FLAG_HIDE_SU)
                || r.has(AppRule.FLAG_BLOCK_NET_AS_ROOT);
    }

    /* ------------------------------------------------------------------ */
    /* Hook points                                                         */
    /* ------------------------------------------------------------------ */

    private static void hookProcessBuilder(SyskilHook host) {
        Class<?> pb;
        try {
            pb = Class.forName("java.lang.ProcessBuilder", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            return;
        }
        XC_MethodHook onStart = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                // start(): no own list; the builder carries the command.
                // startPipeline(): args[0] is List<ProcessBuilder>.
                try {
                    if (param.args.length > 0 && param.args[0] instanceof List<?> l
                            && !l.isEmpty() && l.get(0) instanceof ProcessBuilder) {
                        rewritePipeline(host, param, l);
                    } else {
                        rewriteBuilder(host, (ProcessBuilder) param.thisObject);
                    }
                } catch (Throwable t) {
                    SyskilLog.d(host.pkg() + ": root guard skipped: " + t);
                }
            }
        };
        SyskilHook.hookAll(host, pb, "start", onStart);
        SyskilHook.hookAll(host, pb, "startPipeline", onStart);
    }

    private static void hookRuntimeExec(SyskilHook host) {
        Class<?> rt;
        try {
            rt = Class.forName("java.lang.Runtime", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            return;
        }
        SyskilHook.hookAll(host, rt, "exec", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args.length == 0) return;
                    Object first = param.args[0];
                    commandOf(first);
                    String[] cmd = commandOf(first);
                    if (cmd == null || cmd.length == 0) return;
                    String reason = violate(host.rule(), cmd);
                    if (reason == null) return;
                    SyskilLog.i(host.pkg() + ": root command blocked (" + reason + "): "
                            + truncate(String.join(" ", cmd)));
                    // exec(String) needs a String, exec(String[]/List) a List.
                    if (first instanceof String) {
                        param.args[0] = shell() + " -c 'exit 1'";
                    } else {
                        param.args[0] = deniedCommand();
                    }
                } catch (Throwable t) {
                    SyskilLog.d(host.pkg() + ": root exec guard skipped: " + t);
                }
            }
        });
    }

    /* ------------------------------------------------------------------ */
    /* Rewriting                                                           */
    /* ------------------------------------------------------------------ */

    private static void rewriteBuilder(SyskilHook host, ProcessBuilder pb) {
        if (pb == null) return;
        String[] cmd = commandOf(pb.command());
        if (cmd == null) return;
        String reason = violate(host.rule(), cmd);
        if (reason == null) return;
        SyskilLog.i(host.pkg() + ": root command blocked (" + reason + "): "
                + truncate(String.join(" ", cmd)));
        pb.command(deniedCommand());
    }

    private static void rewritePipeline(SyskilHook host, XC_MethodHook.MethodHookParam param, List<?> list) {
        List<ProcessBuilder> copy = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof ProcessBuilder b)) return;
            String[] cmd = commandOf(b.command());
            if (cmd == null) return;
            String reason = violate(host.rule(), cmd);
            if (reason == null) {
                copy.add(b);
            } else {
                SyskilLog.i(host.pkg() + ": root command blocked (" + reason + "): "
                        + truncate(String.join(" ", cmd)));
                ProcessBuilder denied = new ProcessBuilder(deniedCommand());
                copy.add(denied);
            }
        }
        param.args[0] = copy;
    }

    private static List<String> deniedCommand() {
        return List.of(shell(), "-c", "exit 1");
    }

    /* ------------------------------------------------------------------ */
    /* Policy                                                              */
    /* ------------------------------------------------------------------ */

    /**
     * Returns a human reason when running {@code cmd} from the target is
     * forbidden by {@code r}, {@code null} otherwise.
     */
    static String violate(AppRule r, String[] cmd) {
        if (r == null || !r.isEnabled()) return null;
        String joined = unwrapShell(cmd);
        if (joined == null) return null;

        if (r.has(AppRule.FLAG_HIDE_SU) && invokes(joined, "su")) return "su request";
        if (r.has(AppRule.FLAG_BLOCK_NET_AS_ROOT) && usesNetTool(joined)) return "network tool";
        if (NetMode.restricts(r.net) && networkSettingChange(joined)) return "network state change";
        if (r.camera != CamMode.OFF && cameraProbe(joined)) return "camera probe";
        if (r.mic != MicMode.OFF && micProbe(joined)) return "microphone probe";
        return null;
    }

    private static String unwrapShell(String[] cmd) {
        String joined = String.join(" ", cmd);
        if (cmd.length >= 3 && (base(cmd[0]).equals("sh") || base(cmd[0]).equals("bash"))
                && cmd[1].startsWith("-c")) {
            joined = cmd[2];
        }
        return joined == null || joined.isEmpty() ? null : joined;
    }

    private static String base(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static boolean invokes(String joined, String tool) {
        for (String w : joined.split("[\\s;&|`(){}\\[\\]>]+")) {
            if (base(w).equals(tool)) return true;
        }
        return false;
    }

    private static final String NET_TOOLS = "curl wget nc ncat netcat ping ping6 "
            + "traceroute ssh scp sftp telnet socat iperf tcpdump axel aria2c iptables ip6tables nft "
            + "svc ifconfig ip route";

    private static boolean usesNetTool(String joined) {
        for (String t : NET_TOOLS.split(" ")) {
            if (invokes(joined, t)) return true;
        }
        return false;
    }

    private static boolean networkSettingChange(String joined) {
        String l = joined.toLowerCase(java.util.Locale.ROOT);
        if (!(l.contains("settings") || l.contains("cmd ") || l.contains("svc "))) return false;
        return l.contains("airplane") || l.contains("mobile_data") || l.contains("wifi_enabled")
                || l.contains("data_enabled") || l.contains("setglobal") || l.contains("put global");
    }

    private static boolean cameraProbe(String joined) {
        String l = joined.toLowerCase(java.util.Locale.ROOT);
        return (l.contains("camera") || l.contains("media.camera"))
                && (l.contains("settings") || l.contains("svc ") || l.contains("cmd ")
                    || l.contains("service ") || l.contains("getprop"));
    }

    private static boolean micProbe(String joined) {
        String l = joined.toLowerCase(java.util.Locale.ROOT);
        return l.contains("mic") && (l.contains("settings") || l.contains("svc ")
                || l.contains("cmd ") || l.contains("getprop") || l.contains("audio_server"));
    }

    /* ------------------------------------------------------------------ */

    private static String[] commandOf(Object first) {
        if (first instanceof String[] arr) return arr;
        if (first instanceof List<?> list) {
            String[] out = new String[list.size()];
            for (int i = 0; i < out.length; i++) {
                Object o = list.get(i);
                out[i] = o == null ? "" : o.toString();
            }
            return out;
        }
        if (first instanceof String s) {
            String t = s.trim();
            return t.isEmpty() ? null : t.split("\\s+");
        }
        return null;
    }

    private static String shell() {
        return new java.io.File("/system/bin/sh").exists() ? "/system/bin/sh" : "sh";
    }

    private static String truncate(String s) {
        return s.length() > 120 ? s.substring(0, 120) + "..." : s;
    }
}
