package io.syskil.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.syskil.core.AppRule
import io.syskil.core.RuleSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val title: String) { HOME("首页"), APPS("应用"), PRESETS("预设") }

sealed class Route {
    data object Main : Route()
    data class Detail(val pkg: String) : Route()
    data object Bootstrap : Route()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SyskilTheme { SyskilApp() }
        }
    }
}

@Composable
fun SyskilApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = remember { SyskilRepository(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var route by remember { mutableStateOf<Route>(Route.Main) }
    var tab by remember { mutableStateOf(Tab.HOME) }
    var busy by remember { mutableStateOf(false) }
    var env by remember { mutableStateOf<SyskilRepository.Environment?>(null) }
    var rules by remember { mutableStateOf<RuleSet>(RuleSet.empty()) }
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var managedOnly by remember { mutableStateOf(false) }

    val appMap = remember(apps) { apps.associateBy { it.pkg } }
    val ruleMap = remember(rules) { rules.rules().associateBy { it.pkg } }

    fun refresh() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val e = repo.environment()
                env = e
                rules = runCatching { repo.loadRules() }.getOrDefault(RuleSet.empty())
                if (apps.isEmpty()) {
                    apps = withContext(Dispatchers.IO) { AppEntry.load(context, false) }
                }
            } catch (t: Throwable) {
                snackbar.showSnackbar("刷新失败：${t.message}")
            } finally {
                busy = false
            }
        }
    }

    // Load once on start (also triggers the su prompt on first run).
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { AppEntry.load(context, false) }
        refresh()
    }

    fun afterWrite(error: String?, wasBusy: Boolean = true) {
        busy = false
        if (error != null) {
            scope.launch { snackbar.showSnackbar(error) }
            return
        }
        scope.launch {
            rules = runCatching { repo.loadRules() }.getOrDefault(rules)
            env = repo.environment()
            snackbar.showSnackbar(
                "已保存。若目标应用正在运行，请从最近任务划掉后重新打开；LSPosed 作用域会在重启后完全生效。"
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (route is Route.Main) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    listOf(
                        Tab.HOME to Icons.Filled.Home,
                        Tab.APPS to Icons.Filled.Apps,
                        Tab.PRESETS to Icons.Filled.Bolt,
                    ).forEach { (t, icon) ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(icon, t.title) },
                            label = { Text(t.title, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        when (val r = route) {
            is Route.Detail -> {
                AppDetailScreen(
                    entry = appMap[r.pkg],
                    pkg = r.pkg,
                    initial = ruleMap[r.pkg],
                    busy = busy,
                    onBack = { route = Route.Main },
                    onSave = { rule ->
                        busy = true
                        scope.launch {
                            afterWrite(repo.saveRule(rule))
                        }
                    },
                    onDelete = {
                        busy = true
                        scope.launch { afterWrite(repo.removeRule(r.pkg)) }
                    },
                )
            }
            is Route.Bootstrap -> BootstrapScreen(onBack = { route = Route.Main })
            is Route.Main -> Box(Modifier.padding(pad)) {
                when (tab) {
                    Tab.HOME -> HomeScreen(
                        env = env,
                        rules = rules.rules().toList(),
                        apps = appMap,
                        busy = busy,
                        onRefresh = { refresh() },
                        onOpenApp = { route = Route.Detail(it.pkg) },
                        onPickApps = { tab = Tab.APPS },
                        onOpenBootstrap = { route = Route.Bootstrap },
                        onOpenPresets = { tab = Tab.PRESETS },
                        bottomPadding = pad,
                    )
                    Tab.APPS -> PickerScreen(
                        apps = apps,
                        rules = ruleMap,
                        query = query,
                        onQuery = { query = it },
                        managedOnly = managedOnly,
                        onManagedOnly = { managedOnly = it },
                        onPick = { route = Route.Detail(it.pkg) },
                        contentPadding = PaddingValues(16.dp),
                    )
                    Tab.PRESETS -> PresetScreen(
                        rules = rules.rules().toList(),
                        onApply = { preset, pkgs ->
                            if (pkgs.isEmpty()) {
                                scope.launch { snackbar.showSnackbar("还没有管控任何应用，先到“应用”页选中目标") }
                            } else {
                                busy = true
                                scope.launch { afterWrite(repo.applyPreset(preset, pkgs)) }
                            }
                        },
                        bottomPadding = pad,
                    )
                }
            }
        }
    }

}
