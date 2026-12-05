package io.syskil.core;

/**
 * A named, reusable bundle of settings the manager can apply to many apps at
 * once ("social apps", "banking", "everything except calls", ...).
 *
 * <p>Presets only live in the manager. Applying one writes ordinary
 * {@link AppRule}s, so the module never needs to know about them. Field
 * defaults form the built-in preset set.
 */
public final class Preset implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    public final int id;
    public final String name;
    public final String description;
    public final int flags;
    public final int camera;
    public final int mic;
    public final int net;

    public Preset(int id, String name, String description, int flags, int camera, int mic, int net) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.flags = flags;
        this.camera = camera;
        this.mic = mic;
        this.net = net;
    }

    public AppRule applyTo(String pkg, long now) {
        return new AppRule(pkg, flags | AppRule.FLAG_ENABLED, camera, mic, net, id, "", now);
    }

    /*
     * Built-ins. Ids are stable: they show up in AppRule.preset and in log
     * lines, so never renumber.
     */

    /** Everything off: camera black, mic silent, network blocked. */
    public static final Preset FULL_LOCKDOWN = new Preset(
            1, "full_lockdown", "摄像头黑屏 · 麦克风静音 · 断网",
            AppRule.FLAG_ENABLED | AppRule.FLAG_KILL_ON_START,
            CamMode.BLACK, MicMode.SILENCE, NetMode.BLOCK);

    /** Camera and mic dead, network untouched. */
    public static final Preset CAM_MIC_OFF = new Preset(
            2, "cam_mic_off", "摄像头黑屏 · 麦克风静音",
            AppRule.FLAG_ENABLED | AppRule.FLAG_KILL_ON_START,
            CamMode.BLACK, MicMode.SILENCE, NetMode.OFF);

    /** Camera and mic throw like a revoked permission (apps show their own error). */
    public static final Preset CAM_MIC_THROW = new Preset(
            3, "cam_mic_throw", "摄像头/麦克风抛权限异常",
            AppRule.FLAG_ENABLED,
            CamMode.THROW, MicMode.THROW, NetMode.OFF);

    /** Only the camera is touched. */
    public static final Preset CAMERA_ONLY = new Preset(
            4, "camera_only", "仅摄像头黑屏",
            AppRule.FLAG_ENABLED | AppRule.FLAG_KILL_ON_START,
            CamMode.BLACK, MicMode.OFF, NetMode.OFF);

    /** Only the microphone is touched. */
    public static final Preset MIC_ONLY = new Preset(
            5, "mic_only", "仅麦克风静音",
            AppRule.FLAG_ENABLED | AppRule.FLAG_KILL_ON_START,
            CamMode.OFF, MicMode.SILENCE, NetMode.OFF);

    /** Offline mode: no network at all, camera and mic untouched. */
    public static final Preset OFFLINE = new Preset(
            6, "offline", "断网（局域网也不通）",
            AppRule.FLAG_ENABLED,
            CamMode.OFF, MicMode.OFF, NetMode.BLOCK);

    /** Local network only: updates/LAN still work, internet is dead. */
    public static final Preset LAN_ONLY = new Preset(
            7, "lan_only", "只允许局域网与回环地址",
            AppRule.FLAG_ENABLED,
            CamMode.OFF, MicMode.OFF, NetMode.WHITELIST_LAN);

    /** The app runs in a vacuum: camera, mic, network, audio output. */
    public static final Preset TOTAL_ISOLATION = new Preset(
            8, "total_isolation", "摄像头 · 麦克风 · 网络 · 声音 全部切断",
            AppRule.FLAG_ENABLED | AppRule.FLAG_KILL_ON_START | AppRule.FLAG_BLOCK_OUTPUT,
            CamMode.BLACK, MicMode.SILENCE, NetMode.BLOCK);

    public static final Preset[] ALL = {
            FULL_LOCKDOWN, CAM_MIC_OFF, CAM_MIC_THROW, CAMERA_ONLY, MIC_ONLY,
            OFFLINE, LAN_ONLY, TOTAL_ISOLATION,
    };

    public static Preset byId(int id) {
        for (Preset p : ALL) if (p.id == id) return p;
        return null;
    }
}
