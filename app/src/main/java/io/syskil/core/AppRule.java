package io.syskil.core;

import java.util.Objects;

/**
 * One row of the Syskil rule database: what a single app may or may not do.
 *
 * <p>This class is shared by the manager app (which writes rows) and by the
 * Xposed module (which reads them inside every targeted process), so it must
 * stay a plain data holder with no Android dependencies. Instances are handed
 * to configuration-change hooks in the target process; treat them as
 * immutable and copy before editing.
 *
 * <p>Serialization is a tiny hand written format, one row per byte array:
 * <pre>
 *   version (2) | pkg\0 | flags (2, big endian) | cameraLevel (1) |
 *   micLevel (1) | netLevel (1) | presetId (1) | label\0 | updated (8)
 * </pre>
 * The module never parses JSON on the hot path: a malformed row simply fails
 * {@link #decode(byte[])} and is skipped, and each hooked process only ever
 * decodes the one row that matches its package name.
 */
public final class AppRule implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    /** Bump when the row layout changes; older module builds reject it. */
    private static final int FORMAT = 2;

    /* Flag bits. Unknown bits are preserved and ignored, which lets newer
     * manager builds add options without breaking an older installed module. */
    public static final int FLAG_ENABLED = 1;
    /** Kill camera/mic at process start, before the app can ever ask. */
    public static final int FLAG_KILL_ON_START = 1 << 1;
    /** Block network at prepare() of the socket layer. */
    public static final int FLAG_BLOCK_NET = 1 << 2;
    /** Block DNS lookups made through InetAddress. */
    public static final int FLAG_BLOCK_DNS = 1 << 3;
    /** Block WebView page loads (Java layer; native network still runs). */
    public static final int FLAG_BLOCK_WEBVIEW = 1 << 4;
    /** Hide camera from the package manager (device-provisioned devices only). */
    public static final int FLAG_HIDE_CAMERA = 1 << 5;
    /** Also block audio *output* (sounds, calls). Off by default on purpose. */
    public static final int FLAG_BLOCK_OUTPUT = 1 << 6;
    /** Hook only after the app's own Application.onCreate has run. */
    public static final int FLAG_DEFER_HOOK = 1 << 7;
    public static final int FLAG_RESTRICT_MIC_FOREGROUND = 1 << 8;
    /** Block root-only network tools the app launches (curl/wget/ping/iptables...). */
    public static final int FLAG_BLOCK_NET_AS_ROOT = 1 << 9;
    /** Refuse every su request the app makes (a target with root loses it). */
    public static final int FLAG_HIDE_SU = 1 << 10;

    /** Marker in {@link #level} meaning "process start", i.e. always denied. */
    public static final int LEVEL_ALWAYS = -1;
    public static final int LEVEL_NEVER = Integer.MAX_VALUE;

    public final String pkg;
    public final int flags;

    /** Camera mode, one of {@link CamMode} ids. */
    public final int camera;
    /** Microphone mode, one of {@link MicMode} ids. */
    public final int mic;
    /** Network mode, one of {@link NetMode} ids. */
    public final int net;
    /** Id of the preset that created this row, 0 when hand tuned. */
    public final int preset;
    /** Optional user label, kept in the row so the module can tag logs. */
    public final String label;
    public final long updated;

    public AppRule(String pkg, int flags, int camera, int mic, int net,
                   int preset, String label, long updated) {
        this.pkg = Objects.requireNonNull(pkg, "pkg");
        this.flags = flags;
        this.camera = camera;
        this.mic = mic;
        this.net = net;
        this.preset = preset;
        this.label = label == null ? "" : label;
        this.updated = updated;
    }

    /* ------------------------------------------------------------------ */
    /* Levels                                                              */
    /* ------------------------------------------------------------------ */

    public boolean cameraEnabled() {
        return camera != CamMode.OFF;
    }

    public boolean micEnabled() {
        return mic != MicMode.OFF;
    }

    public boolean netEnabled() {
        return net != NetMode.OFF;
    }

    public boolean has(int flag) {
        return (flags & flag) != 0 && isEnabled();
    }

    public boolean isEnabled() {
        return (flags & FLAG_ENABLED) != 0;
    }

    /**
     * A row that lets the app do everything is the same as no row at all. The
     * manager prunes such rows on save, but an in-memory default row may also
     * be one.
     */
    public boolean isNoOp() {
        return camera == CamMode.OFF && mic == MicMode.OFF && net == NetMode.OFF
                && (flags & (FLAG_KILL_ON_START | FLAG_BLOCK_OUTPUT
                | FLAG_RESTRICT_MIC_FOREGROUND | FLAG_BLOCK_NET_AS_ROOT
                | FLAG_HIDE_SU)) == 0;
    }

    /* ------------------------------------------------------------------ */
    /* Copy helpers                                                        */
    /* ------------------------------------------------------------------ */

    public AppRule withFlags(int newFlags) {
        return new AppRule(pkg, newFlags, camera, mic, net, preset, label, updated);
    }

    public AppRule withFlag(int flag, boolean on) {
        return withFlags(on ? flags | flag : flags & ~flag);
    }

    public AppRule withCamera(int m) {
        return new AppRule(pkg, flags, m, mic, net, preset, label, updated);
    }

    public AppRule withMic(int m) {
        return new AppRule(pkg, flags, camera, m, net, preset, label, updated);
    }

    public AppRule withNet(int m) {
        return new AppRule(pkg, flags, camera, mic, m, preset, label, updated);
    }

    public AppRule withLabel(String s) {
        return new AppRule(pkg, flags, camera, mic, net, preset, s, updated);
    }

    public AppRule withPreset(int p) {
        return new AppRule(pkg, flags, camera, mic, net, p, label, updated);
    }

    public AppRule touch(long now) {
        return new AppRule(pkg, flags, camera, mic, net, preset, label, now);
    }

    public AppRule withClearedKillOnStart() {
        return withFlag(FLAG_KILL_ON_START, false);
    }

    /** Default row for an app that got picked in the manager. */
    public static AppRule defaults(String pkg, long now) {
        return new AppRule(pkg, FLAG_ENABLED | FLAG_KILL_ON_START,
                CamMode.DENY, MicMode.DENY, NetMode.OFF, 0, "", now);
    }

    /** Rule used when the stored database is unreadable inside a target. */
    public static AppRule failClosed(String pkg) {
        return new AppRule(pkg, FLAG_ENABLED,
                CamMode.DENY, MicMode.DENY, NetMode.OFF, 0, "", 0L);
    }

    /* ------------------------------------------------------------------ */
    /* Serialization                                                       */
    /* ------------------------------------------------------------------ */

    public byte[] encode() {
        byte[] p = pkg.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] l = label.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int size = 1 + p.length + 1 + 2 + 1 + 1 + 1 + 1 + l.length + 1 + 8;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(size);
        b.put((byte) FORMAT);
        b.put(p).put((byte) 0);
        b.put((byte) ((flags >>> 8) & 0xFF));
        b.put((byte) (flags & 0xFF));
        b.put(levelByte(camera));
        b.put(levelByte(mic));
        b.put(levelByte(net));
        b.put((byte) (preset & 0xFF));
        b.put(l).put((byte) 0);
        b.putLong(updated);
        return b.array();
    }

    public static AppRule decode(byte[] data) {
        if (data == null || data.length < 15) return null;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(data);
        int format = b.get() & 0xFF;
        if (format != FORMAT) return null;
        String pkg = readCString(b);
        if (pkg == null || pkg.isEmpty()) return null;
        int flags = ((b.get() & 0xFF) << 8) | (b.get() & 0xFF);
        int cam = CamMode.fromByte(b.get());
        int mic = MicMode.fromByte(b.get());
        int net = NetMode.fromByte(b.get());
        int preset = b.get() & 0xFF;
        String label = readCString(b);
        if (label == null) label = "";
        long updated = b.remaining() >= 8 ? b.getLong() : 0L;
        return new AppRule(pkg, flags, cam, mic, net, preset, label, updated);
    }

    /** Modes stay 0..4; -1 (always) and MAX (never) do not survive a byte. */
    private static byte levelByte(int level) {
        return (byte) (level < 0 ? 0 : Math.min(level, 255));
    }

    private static String readCString(java.nio.ByteBuffer b) {
        int start = b.position();
        int end = -1;
        for (int i = start; i < b.limit(); i++) {
            if (b.get(i) == 0) {
                end = i;
                break;
            }
        }
        if (end < 0) return null;
        byte[] chunk = new byte[end - start];
        b.get(chunk);
        b.get(); // NUL
        return new String(chunk, java.nio.charset.StandardCharsets.UTF_8);
    }

    /* ------------------------------------------------------------------ */

    @Override
    public String toString() {
        return "AppRule{" + pkg + " flags=" + flags + " cam=" + CamMode.name(camera)
                + " mic=" + MicMode.name(mic) + " net=" + NetMode.name(net)
                + " preset=" + preset + "}";
    }
}
