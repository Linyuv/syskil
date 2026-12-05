package io.syskil.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.syskil.core.AppRule
import io.syskil.core.CamMode
import io.syskil.core.MicMode
import io.syskil.core.NetMode
import io.syskil.core.Preset
import io.syskil.core.RuleSet
import io.syskil.core.SuShell
import io.syskil.core.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything the screens need, behind one suspend facade. */
class SyskilRepository(context: Context) {

    private val app = context.applicationContext
    private val shell: Shell = SuShell()
    private val rules = RuleRepository(shell)

    suspend fun loadRules(): RuleSet = withContext(Dispatchers.IO) { rules.reload() }

    suspend fun saveRule(rule: AppRule): String? = withContext(Dispatchers.IO) {
        val current = rules.load()
        val next = RuleSet.from(current)
        if (rule.isNoOp || !rule.isEnabled) next.remove(rule.pkg) else next.put(rule)
        rules.save(next)
    }

    suspend fun removeRule(pkg: String): String? = withContext(Dispatchers.IO) {
        val current = rules.load()
        val next = RuleSet.from(current)
        next.remove(pkg)
        rules.save(next)
    }

    suspend fun clearAll(): String? = withContext(Dispatchers.IO) { rules.clear() }

    /** Applies a preset to a list of packages in one write. */
    suspend fun applyPreset(preset: Preset, pkgs: Collection<String>): String? =
        withContext(Dispatchers.IO) {
            val current = rules.load()
            val next = RuleSet.from(current)
            val now = System.currentTimeMillis()
            pkgs.forEach { next.put(preset.applyTo(it, now)) }
            rules.save(next)
        }

    suspend fun hasRoot(): Boolean = withContext(Dispatchers.IO) { SuShell.isRoot() }

    suspend fun environment(): Environment = withContext(Dispatchers.IO) {
        val root = SuShell.isRoot()
        val db = try {
            if (root) shell.cat(io.syskil.core.RuleStore.FILE) else null
        } catch (t: Throwable) {
            null
        }
        val rs = db?.let { RuleSet.decode(it) }
        val dbAge = try {
            val stat = shell.exec(
                "ls -l " + io.syskil.core.RuleStore.FILE + " 2>/dev/null | awk '{print \$6, \$7, \$8}'"
            )
            if (stat.ok()) stat.out.trim() else ""
        } catch (t: Throwable) {
            ""
        }
        Environment(
            root = root,
            sdk = Build.VERSION.SDK_INT,
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            moduleInstalled = xposedModuleInstalled(),
            lsposedManager = lsposedManagerInstalled(),
            ruleCount = rs?.size() ?: 0,
            dbMtime = dbAge,
        )
    }

    private fun xposedModuleInstalled(): Boolean {
        return try {
            val pi = app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
            pi.metaData?.getBoolean("xposedmodule") == true
        } catch (t: Throwable) {
            false
        }
    }

    private fun lsposedManagerInstalled(): Boolean {
        for (p in listOf("org.lsposed.manager", "de.robv.android.xposed.installer")) {
            try {
                app.packageManager.getPackageInfo(p, 0)
                return true
            } catch (t: Throwable) {
                // not installed
            }
        }
        return false
    }

    /** Pretty type label for the app list. */
    fun describe(rule: AppRule?): String = Labels.summary(rule)

    data class Environment(
        val root: Boolean,
        val sdk: Int,
        val device: String,
        val moduleInstalled: Boolean,
        val lsposedManager: Boolean,
        val ruleCount: Int,
        val dbMtime: String,
    )

    companion object {
        /** Applies a preset on top of an existing rule, keeping uncapped fields. */
        fun merge(existing: AppRule?, preset: Preset, pkg: String, now: Long): AppRule {
            val base = preset.applyTo(pkg, now)
            if (existing == null) return base
            return AppRule(
                pkg,
                base.flags,
                if (base.camera == CamMode.OFF) existing.camera else base.camera,
                if (base.mic == MicMode.OFF) existing.mic else base.mic,
                if (base.net == NetMode.OFF) existing.net else base.net,
                preset.id,
                existing.label,
                now,
            )
        }
    }
}
