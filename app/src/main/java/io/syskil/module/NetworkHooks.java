package io.syskil.module;

import io.syskil.core.AppRule;
import io.syskil.core.NetMode;
import io.syskil.core.Policy;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * Network enforcement, in-process, at the Java socket layer.
 *
 * <h2>Hook points</h2>
 * <ul>
 *   <li>{@code java.net.Socket.connect*}: TCP and connected UDP for every
 *       client written on {@code java.net}: OkHttp, HttpURLConnection,
 *       Retrofit, gRPC-java, Netty's NIO channel path. Denial happens before
 *       a packet is handed to the kernel and raises the same
 *       {@link IOException} an unreachable network does, so the app takes its
 *       offline path instead of crashing.</li>
 *   <li>{@code InetAddress.getByName/getAllByName} and
 *       {@code libcore.io.InetAddresses.lookupAllHostAddr}: DNS, with
 *       {@link java.net.UnknownHostException} on denial.</li>
 *   <li>{@code DatagramSocket.send/connect}: UDP, covering DNS-over-UDP and
 *       QUIC clients.</li>
 * </ul>
 *
 * <h2>Deliberately not hooked</h2>
 * {@code ServerSocket}, {@code Socket.bind}, inbound {@code accept}: inbound
 * is not the threat model and blocking it breaks local servers and media
 * callbacks.
 *
 * <h2>Limitations</h2>
 * This is the Java layer. A library that speaks TCP in its own native code
 * (bundled curl, lwIP, some game engines) is not covered here;
 * {@code RootManager} installs a per-uid {@code iptables} owner rule for that
 * case, which survives process restarts and covers the app's native stack.
 */
public final class NetworkHooks {

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private final SyskilHook host;

    private NetworkHooks(SyskilHook host) {
        this.host = host;
    }

    /** True when the current app rule needs any network hook at all. */
    private static boolean wants(AppRule r) {
        if (r == null || !r.isEnabled()) return false;
        return NetMode.restricts(r.net) || r.has(AppRule.FLAG_BLOCK_DNS)
                || r.has(AppRule.FLAG_BLOCK_WEBVIEW);
    }

    public static void install(SyskilHook host) {
        if (!INSTALLED.compareAndSet(false, true)) return;
        if (!wants(host.rule())) return;
        NetworkHooks h = new NetworkHooks(host);
        h.hookSocket();
        h.hookDns();
        h.hookDatagram();
    }

    /* ------------------------------------------------------------------ */
    /* TCP                                                                 */
    /* ------------------------------------------------------------------ */

    private void hookSocket() {
        Class<?> socket;
        try {
            socket = Class.forName("java.net.Socket", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            SyskilLog.w(host.pkg() + ": no java.net.Socket: " + t);
            return;
        }
        XC_MethodHook onConnect = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length == 0) return;
                String hostName = addressHost(param.args[0]);
                if (!blocked(hostName)) return;
                SyskilLog.i(host.pkg() + ": tcp " + hostName + " -> blocked");
                SyskilHook.fail(param, new IOException("Network is unreachable (blocked by Syskil)"));
            }
        };
        try {
            SyskilHook.hookAll(host, socket, "connect", onConnect);
        } catch (Throwable t) {
            SyskilLog.w(host.pkg() + ": Socket.connect hook failed: " + t);
        }

        /* URLConnection without a Socket subclass: the common JVM path is
         * still socket based, but a conservative extra guard on URL is cheap. */
        try {
            Class<?> url = Class.forName("java.net.URL", false, ClassLoader.getSystemClassLoader());
            SyskilHook.hookAll(host, url, "openConnection", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args.length > 0) return; // explicit Proxy goes through Socket anyway
                    String h;
                    try {
                        h = ((java.net.URL) param.thisObject).getHost();
                    } catch (Throwable t) {
                        return;
                    }
                    if (!blockedForUrl(h)) return;
                    SyskilLog.i(host.pkg() + ": URL.openConnection " + h + " -> blocked");
                    SyskilHook.fail(param, new IOException("Network is unreachable (blocked by Syskil)"));
                }
            });
        } catch (Throwable t) {
            SyskilLog.d(host.pkg() + ": no URL hook: " + t);
        }
    }

    private static String addressHost(Object addr) {
        if (addr instanceof java.net.InetSocketAddress a) {
            java.net.InetAddress ia = a.getAddress();
            return ia == null ? a.getHostString() : ia.getHostAddress();
        }
        return addr == null ? null : addr.toString();
    }

    private boolean blockedForUrl(String hostName) {
        AppRule r = host.rule();
        if (r == null || !r.isEnabled()) return false;
        if (r.net == AppRule.LEVEL_NEVER) return false;
        /* A URL is a name; it is a network flow regardless of resolver. */
        return Policy.netBlockedFor(r, hostName == null ? null : "url:" + hostName);
    }

    /* ------------------------------------------------------------------ */
    /* DNS                                                                 */
    /* ------------------------------------------------------------------ */

    private void hookDns() {
        Class<?> inet;
        try {
            inet = Class.forName("java.net.InetAddress", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            return;
        }
        XC_MethodHook onLookup = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length < 1) return;
                AppRule r = host.rule();
                if (!Policy.dnsBlocked(r)) return;
                String name = null;
                for (Object a : param.args) {
                    if (a instanceof String s) {
                        name = s;
                        break;
                    }
                }
                if (name == null || io.syskil.core.IP.isV4(name) || io.syskil.core.IP.isV6(name)) return;
                SyskilLog.i(host.pkg() + ": DNS " + name + " -> blocked");
                SyskilHook.fail(param, new java.net.UnknownHostException(name));
            }
        };
        for (String m : new String[]{"getByName", "getAllByName", "getAllByNameOnNet", "getByNameOnNet"}) {
            try {
                SyskilHook.hookAll(host, inet, m, onLookup);
            } catch (Throwable ignored) {
            }
        }
        /* Native resolver entry point used by InetAddress, and by callers
         * that go straight to libcore. */
        try {
            Class<?> addresses = Class.forName("libcore.io.InetAddresses", false, ClassLoader.getSystemClassLoader());
            SyskilHook.hookAll(host, addresses, "lookupAllHostAddr", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args.length == 0) return;
                    AppRule r = host.rule();
                    if (!Policy.dnsBlocked(r)) return;
                    SyskilLog.i(host.pkg() + ": DNS lookup -> blocked");
                    SyskilHook.fail(param, new java.net.UnknownHostException(
                            String.valueOf(param.args[0])));
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /* ------------------------------------------------------------------ */
    /* UDP                                                                 */
    /* ------------------------------------------------------------------ */

    private void hookDatagram() {
        Class<?> datagram;
        try {
            datagram = Class.forName("java.net.DatagramSocket", false, ClassLoader.getSystemClassLoader());
        } catch (Throwable t) {
            return;
        }
        XC_MethodHook onAddr = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length == 0) return;
                Object a = param.args[0];
                String ip = null;
                if (a instanceof java.net.InetSocketAddress addr) {
                    ip = addr.getHostString();
                } else if (a instanceof java.net.DatagramPacket p) {
                    java.net.InetAddress ia = p.getAddress();
                    ip = ia == null ? null : ia.getHostAddress();
                }
                if (!blocked(ip)) return;
                SyskilLog.i(host.pkg() + ": udp " + ip + " -> blocked");
                SyskilHook.fail(param, new java.net.SocketException("Network is unreachable (blocked by Syskil)"));
            }
        };
        for (String m : new String[]{"send", "connect"}) {
            try {
                SyskilHook.hookAll(host, datagram, m, onAddr);
            } catch (Throwable ignored) {
            }
        }
    }

    /* ------------------------------------------------------------------ */

    private boolean blocked(String hostName) {
        AppRule r = host.rule();
        if (r == null || !r.isEnabled()) return false;
        if (r.net == AppRule.LEVEL_NEVER) return false;
        return Policy.netBlockedFor(r, hostName);
    }
}
