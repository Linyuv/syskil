package io.syskil.app

import io.syskil.core.AppRule
import io.syskil.core.CamMode
import io.syskil.core.MicMode
import io.syskil.core.NetMode
import io.syskil.core.Preset

object Labels {
    val camera = listOf("放行", "黑屏", "静默拒绝", "抛权限异常", "替换画面", "永远拦截", "永不拦截")
    val mic = listOf("放行", "静默", "静默拒绝", "抛权限异常", "替换音频", "永远拦截", "永不拦截")
    val net = listOf("放行", "全部断网", "仅局域网", "仅本机", "仅断 DNS", "永远拦截", "永不拦截")

    val cameraHint = listOf(
        "摄像头正常使用",
        "相机能打开，但拿不到任何传感器画面（全黑）",
        "相机调用静默失败，不抛异常",
        "每次打开相机抛 SecurityException，像权限被撤销",
        "用固定画面替代真实画面（需 root 放置素材）",
        "任何时刻都不允许，包括开机后立即打开",
        "即使预设里禁用了也不会被拦住",
    )
    val micHint = listOf(
        "麦克风正常录音",
        "录音器能开，读到的全是静音",
        "录音器创建失败，不抛异常",
        "创建录音器时抛 SecurityException",
        "用固定音频替代真实录音（需 root 放置素材）",
        "任何时刻都不允许",
        "即使预设里禁用了也不会被拦住",
    )
    val netHint = listOf(
        "网络正常",
        "所有出站连接在发出前被拦截",
        "只允许访问 127.0.0.1 和局域网地址",
        "只允许访问本机回环地址",
        "只拦 DNS，已知 IP 的连接照常",
        "任何时刻都不允许联网",
        "即使预设里禁用了也不会被拦住",
    )

    fun camLabel(m: Int) = camera[CamMode.labelIndex(m)]
    fun micLabel(m: Int) = mic[MicMode.labelIndex(m)]
    fun netLabel(m: Int) = net[NetMode.labelIndex(m)]

    fun summary(rule: AppRule?): String {
        if (rule == null || !rule.isEnabled) return "未管控"
        val parts = mutableListOf<String>()
        if (rule.camera != CamMode.OFF) parts += "相机·${camLabel(rule.camera)}"
        if (rule.mic != MicMode.OFF) parts += "麦克风·${micLabel(rule.mic)}"
        if (rule.net != NetMode.OFF) parts += "网络·${netLabel(rule.net)}"
        return if (parts.isEmpty()) "未管控（未选任何限制）" else parts.joinToString("  ")
    }

    fun presetName(p: Preset?) = p?.description ?: "自定义"
}
