package com.panl.installer.corepatch

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.panl.installer.corepatch.Config
import io.github.libxposed.service.XposedService

/**
 * 设置页 ↔ 核心破解模块之间的桥。
 *
 * 开关存在 LSPosed 的远程 prefs（"conf"）里：应用进程写，system_server 里的
 * 模块用同一份读，所以改完不用重启，下一次安装就按新配置走。
 */
object CorePatchPrefs {

    /** 是否连上了 LSPosed 服务——连上说明模块已被 LSPosed 识别并启用。 */
    var connected by mutableStateOf(false)
        private set

    /** LSPosed 报告的生效范围，包含 system 才是真的在系统框架里跑。 */
    var scope: List<String> by mutableStateOf(emptyList())
        private set

    private var service: XposedService? = null
    private var appContext: android.content.Context? = null

    /**
     * 本地镜像：LSPosed 的 remote prefs 在**模块 APK 更新时会被清空**
     * （每次装新版安装器都会触发模块重载），模块重新读取就是一片默认 false，
     * 表现就是「每次更新后核心破解开关全关」。
     *
     * 所以应用侧自己留一份，连上服务后先把它补写回去，再让模块重新发布状态。
     */
    private var mirror: SharedPreferences? = null
    private const val MIRROR_NAME = "corepatch_conf"

    /**
     * 模块发布到 Settings.Global 的真实状态；应用侧读远程 prefs 是读不到别人写的值的。
     * 用 Compose 状态存，刷新后界面能跟着重组。
     */
    var state: Map<String, Boolean> by mutableStateOf(emptyMap())
        private set

    /** 本次会话里用户改过的值，优先于快照。 */
    private val overrides = mutableMapOf<String, Boolean>()

    /** 模块是否真正作用于系统框架。 */
    val activeInSystem: Boolean get() = connected && scope.contains("system")

    fun bind(xposedService: XposedService, context: android.content.Context) {
        runCatching {
            service = xposedService
            appContext = context.applicationContext
            scope = xposedService.scope.toList()
            connected = true
            mirror = context.applicationContext
                .getSharedPreferences(MIRROR_NAME, android.content.Context.MODE_PRIVATE)
            restoreMirrorIntoRemote()
            refreshState()
        }
    }

    /**
     * 把本地镜像补写回 remote prefs。
     *
     * 只在「remote 和镜像不一致」时才写，避免每次进页面都无谓地触发模块重组；
     * 补写成功后模块的 SharedPreferences 监听会自己 publishStateToGlobal()，
     * 界面读到的状态随之恢复。
     */
    private fun restoreMirrorIntoRemote() {
        val p = prefs() ?: return
        val m = mirror ?: return
        val booleans = m.all.filterValues { it is Boolean }
        if (booleans.isEmpty()) return
        val restorable = booleans.filter { (k, v) -> p.getBoolean(k, false) != v }
        if (restorable.isEmpty()) return
        runCatching {
            val e = p.edit()
            restorable.forEach { (k, v) -> e.putBoolean(k, v as Boolean) }
            e.apply()
        }
    }

    fun unbind() {
        service = null
        scope = emptyList()
        connected = false
    }

    /**
     * 每次都重新取一次代理。
     *
     * 之前把 `getRemotePreferences` 的结果缓存在字段里，读到的永远是绑定那一刻的快照
     * （基本全 false），界面上就会出现「模块里明明开着、这里全显示关」。
     */
    private fun prefs(): SharedPreferences? =
        runCatching { service?.getRemotePreferences("conf") }.getOrNull()

    /** 重新从模块发布的状态里取一次（页面打开时调）。 */
    fun refreshState() {
        val ctx = appContext ?: return
        state = runCatching {
            val raw = android.provider.Settings.Global.getString(
                ctx.contentResolver,
                Config.GLOBAL_STATE_KEY
            ) ?: return@runCatching emptyMap()
            raw.split(';').mapNotNull { seg ->
                val i = seg.indexOf('=')
                if (i <= 0) null else seg.substring(0, i) to (seg.substring(i + 1) == "1")
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    fun get(key: String): Boolean {
        overrides[key]?.let { return it }
        // 本地镜像是「用户上次的选择」，比模块发布出来的 Global 快照可信：
        // 更新后模块手里是空的，Global 会是一片 false，而用户其实没关过。
        mirror?.let { if (it.contains(key)) return it.getBoolean(key, false) }
        state[key]?.let { return it }
        return runCatching { prefs()?.getBoolean(key, false) ?: false }.getOrDefault(false)
    }

    fun set(key: String, value: Boolean) {
        overrides[key] = value
        mirror?.edit()?.putBoolean(key, value)?.apply()
        prefs()?.edit()?.putBoolean(key, value)?.apply()
    }
}
