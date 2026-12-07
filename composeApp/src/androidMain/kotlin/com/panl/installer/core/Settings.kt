package com.panl.installer.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * 全局设置。字段本身是 Compose 状态，读写即落盘，界面直接 `settings.xxx` 就能响应。
 *
 * 和 PUI Demo 里的 PuiPrefs 同一套做法：只在需要「改完立刻生效 + 重启还在」的地方用。
 */
class Settings private constructor(private val sp: SharedPreferences) {

    /** 安装成功后删除目标 APK 文件。 */
    var deleteApkAfterInstall: Boolean by bool("delete_apk_after_install", false)

    /** 刷入模块后，顺带安装模块包里自带的 APK（LSPosed 那类）。 */
    var installModuleApks: Boolean by bool("install_module_apks", false)

    /** 删除前弹一次确认（防止误删用户唯一的安装包）。 */
    var confirmBeforeDelete: Boolean by bool("confirm_before_delete", true)

    /**
     * 自动卸载：不再弹「卸载应用？」二次确认，点了就卸。
     *
     * 卸载会连应用数据一起删，所以默认关。
     */
    var autoUninstall: Boolean by bool("auto_uninstall", false)

    /** 检测到 AOSP 公开测试密钥时在安装页给出警告。 */
    var warnAospSignature: Boolean by bool("warn_aosp_signature", true)

    /** 安装 / 卸载结束后发通知。 */
    var showNotification: Boolean by bool("show_notification", true)

    /** 安装前校验 APK 完整性（zip 结构 + 签名块可解析）。 */
    var verifyBeforeInstall: Boolean by bool("verify_before_install", true)

    /** 界面语言：system（跟随系统）/ zh / en。 */
    var language: String by string("language", "system")

    /** 外观：System / Light / Dark。 */
    var themeMode: String by string("theme_mode", "System")

    /** 安全模式：禁止伪造安装者 / 测试包等操作；检测到系统拦截安装时自动开启。 */
    var safeMode: Boolean by bool("safe_mode", false)

    /** 应用列表是否显示系统应用。默认关：系统应用能卸载，误操作容易开不了机。 */
    var showSystemApps: Boolean by bool("show_system_apps", false)

    /** 主题色来源：Default（PUI 洋红）/ Wallpaper（跟随壁纸）/ Custom（自定义 ARGB）。 */
    var themeAccentMode: String by string("theme_accent_mode", "Default")

    /** 自定义主题色，ARGB 整数。默认就是 PUI 的洋红 #BE3455。 */
    var themeAccentArgb: Int by int("theme_accent_argb", 0xFFBE3455.toInt())

    // ---------------- 模糊 / 毛玻璃（对应 PUI 令牌页那组开关） ----------------

    /** 顶部渐进模糊 + 导航栏毛玻璃总开关。关掉整屏不再挂 RenderEffect。 */
    var blurEnabled: Boolean by bool("blur_enabled", true)

    /** 顶部渐进模糊深度，单位 px（2~100）。 */
    var topBlurPx: Int by int("top_blur_px", 72)

    /** 卡片（对话框）展开时背景的模糊半径，单位 px（0~120）。 */
    var cardBlurPx: Int by int("card_blur_px", 64)

    // ---- 振动反馈（百分比 0~100，0 = 关闭该场景） ----
    /** 列表滚到顶/到底。 */
    var hapticEdge: Int by int("haptic_edge", 55)
    /** 开关打开/关闭。 */
    var hapticToggle: Int by int("haptic_toggle", 50)
    /** 点选列表项/分段控件。 */
    var hapticSelect: Int by int("haptic_select", 45)
    /** 安装完成。 */
    var hapticInstall: Int by int("haptic_install", 85)

    /** 关闭遮罩：浮窗 / 弹窗背后不再压那层灰黑。 */
    var noScrim: Boolean by bool("no_scrim", false)

    /** 导航栏毛玻璃半径，单位 px（2~64）。 */
    var navBlurPx: Int by int("nav_blur_px", 48)

    /** 导航栏玻璃底色不透明度，0~100（%）。 */
    var navGlassPercent: Int by int("nav_glass_percent", 100)

    // ---------------- 安装界面形态 ----------------

    /** 安装页形态：Sheet（底部浮窗）/ Full（全屏）。 */
    var installStyle: String by string("install_style", "Sheet")

    /** 实时通知模式：解析完直接装，不再弹「装不装」。 */
    var autoInstallLive: Boolean by bool("auto_install_live", false)

    /** 自动安装结束后，用横幅把完成通知弹出来。 */
    var popupOnDone: Boolean by bool("popup_on_done", false)

    /** 浮窗位置：Bottom（贴底）/ Center（居中）。 */
    var sheetPosition: String by string("sheet_position", "Bottom")

    /** 安装成功后多少秒自动清掉通知；0 = 从不。 */
    var autoClearSeconds: Int by int("auto_clear_seconds", 15)

    /**
     * 走不走「实时通知」（Android 16 Live Updates / ColorOS 流体云胶囊）。
     *
     * 跟**安装样式**走：纯「实时通知」和「浮窗+通知」都要提升成胶囊
     * （后者只是把确认界面换回浮窗，安装过程一样交给前台服务）；
     * 浮窗 / 全屏模式下即使安装结束也只发普通通知，不弹胶囊。
     */
    val notificationsLive: Boolean
        get() = installStyle == "Live" || installStyle == "SheetLive"

    /**
     * 支持 `.apk.1` 安装包。
     *
     * 腾讯 QQ / 微信把文件上传再下载回来后，会把 `xxx.apk` 改名成 `xxx.apk.1`，
     * 系统认不出这是安装包。打开这个开关就按普通 APK 处理（默认开）。
     */
    var apk1Support: Boolean by bool("apk1_support", true)

    // ---------------- 安装器全局设置（移植自 InstallerX-Revived） ----------------

    /**
     * 启用模块刷写：选到 zip 模块时，安装器可以直接把它交给 Magisk / KernelSU / APatch 刷入。
     *
     * 默认开 —— 用户点开一个模块 zip 就是想刷它，不用再去设置里开一遍。
     */
    var moduleFlashEnabled: Boolean by bool("module_flash_enabled", true)

    /**
     * 启用来源预设：只有列表里的应用才能发起安装。
     *
     * 默认关 —— 列表只是「备好的一份白名单」，不打开就不生效，免得新装机器上
     * 从文件管理器点 apk 就被自己拦住。安装器自己发起的一律放行。
     */
    var sourcePresetEnabled: Boolean by bool("source_preset_enabled", false)

    /** 包名黑名单，一行一个（支持「包名 显示名」）。命中的包直接拒绝安装。 */
    var blacklistPackagesRaw: String by string("blacklist_packages", "")

    /**
     * 受管安装器包（来源预设），一行一个。非空时只允许这些应用发起安装。
     *
     * 默认给两个常见来源（adb shell / Play 商店），安装器自己也始终放行，
     * 所以应用内的「选择安装包」不受影响。清空列表 = 不限制。
     */
    var managedInstallerPackagesRaw: String by string(
        "managed_installer_packages",
        DEFAULT_SOURCES
    )

    /** SharedUID 黑名单，一行一个（支持「UID 名称 uid值」）。命中的包直接拒绝安装。 */
    var blacklistSharedUidRaw: String by string("blacklist_shared_uid", "")

    /** 黑名单包名集合（小写）。 */
    val blacklistPackages: Set<String>
        get() = blacklistPackagesRaw.lineSequence()
            .map { it.trim().substringBefore(' ').lowercase() }
            .filter { it.isNotBlank() }
            .toSet()

    /** SharedUID 黑名单值集合（整串，比如 android.uid.phone）。 */
    val blacklistSharedUids: Set<String>
        get() = blacklistSharedUidRaw.lineSequence()
            .map { it.trim().substringAfterLast(' ').trim() }
            .filter { it.isNotBlank() }
            .toSet()

    /** 受管安装器包名集合（小写）。 */
    val managedInstallerPackages: Set<String>
        get() = managedInstallerPackagesRaw.lineSequence()
            .map { it.trim().substringBefore(' ').lowercase() }
            .filter { it.isNotBlank() }
            .toSet()

    /**
     * 安装时登记给系统的「安装途径」（应用详情页那一行读的就是它）。
     *
     * 取来源预设里的**第一项** —— 顺序就是优先级，排第一的那个包名就是这次安装的来源；
     * 列表为空（或整行都空）时退回 com.android.shell。
     */
    val preferredInstallerPackage: String
        get() = managedInstallerPackagesRaw.lineSequence()
            .map { it.trim().substringBefore(' ').trim() }
            .firstOrNull { it.isNotBlank() }
            ?: "com.android.shell"

    /**
     * 允许卸载系统应用（含预装）。
     *
     * 系统应用的 APK 在 /system 里，普通卸载接口只能摘掉更新；开了这个开关就走
     * root 的 `pm uninstall --user 0`，对当前用户整包卸掉（和设置里的「卸载」一个效果）。
     * 危险操作，默认关。
     */
    var allowUninstallSystemApps: Boolean by bool("allow_uninstall_system_apps", false)

    /**
     * 彻底卸载系统应用：连系统分区里的 APK 一起抹掉。
     *
     * 系统分区（system / system_ext / product 等）是 EROFS 只读，删不掉实体文件，
     * 所以这里走**挂载遮罩**：写一个只含 `.replace` 的 Magisk/KernelSU 模块，
     * 重启后那个目录会被空目录盖住，等于从系统里消失。比 remount 改分区安全得多，
     * 想恢复只要把模块目录删掉再重启。默认关。
     */
    var deepUninstallSystemApps: Boolean by bool("deep_uninstall_system_apps", false)

    /**
     * 安装前要求生物识别（指纹 / 面容 / 锁屏密码）确认。
     *
     * 移植自 InstallerX-Revived 的 require_biometric_auth：防止手机在解锁状态被人
     * 随手装一个包。默认关，开了之后每次点「安装」都要过一次系统认证。
     */
    var biometricBeforeInstall: Boolean by bool("biometric_before_install", false)

    /** 浮窗背后那层系统模糊的半径（px，2–100）。 */
    var sheetBlurPx: Int by int("sheet_blur_px", 60)

    /** 是否显示欧加系应用的 OSDK 目标版本（AndroidManifest 的 min/maxOsdkVersion）。 */
    var showOsdk: Boolean by bool("show_osdk", true)

    /**
     * 老版本没有「来源预设」这一项，读出来是空串。这里只在**从没播种过**时补上出厂值，
     * 用户自己清空过列表（seeded 已置位）就不再干预；出厂值本身变化靠 rev 号做一次性迁移。
     */
    private fun seedSourceDefaults() {
        // rev 记录出厂默认改到第几版：0/1 = 老的三个来源，2 = 去掉 heytap 应用市场
        val seeded = sp.getBoolean("managed_sources_seeded", false)
        var rev = sp.getInt("managed_sources_rev", if (seeded) 1 else 0)

        if (rev < 1) {
            if (sp.getString("managed_installer_packages", null).isNullOrBlank()) {
                managedInstallerPackagesRaw = DEFAULT_SOURCES
            }
            rev = 1
        }

        // rev 2：出厂默认里去掉了 com.heytap.market（只有 OPPO 系机器才有，别家装了也没用），
        // 已经播种过的设备跟着清一次，用户之后再加回来就不动了
        if (rev < 2) {
            val cur = sp.getString("managed_installer_packages", "").orEmpty()
            if (cur.lineSequence().any { it.trim().equals(HEYTAP_MARKET, ignoreCase = true) }) {
                managedInstallerPackagesRaw = cur.lineSequence()
                    .filterNot { it.trim().equals(HEYTAP_MARKET, ignoreCase = true) }
                    .joinToString("\n")
                    .trim()
            }
            rev = 2
        }

        sp.edit()
            .putBoolean("managed_sources_seeded", true)
            .putInt("managed_sources_rev", rev)
            .apply()
    }

    private fun bool(key: String, default: Boolean) = Pref(sp.getBoolean(key, default)) {
        sp.edit().putBoolean(key, it).apply()
    }

    private fun int(key: String, default: Int) = Pref(sp.getInt(key, default)) {
        sp.edit().putInt(key, it).apply()
    }

    private fun string(key: String, default: String) = Pref(sp.getString(key, default) ?: default) {
        sp.edit().putString(key, it).apply()
    }

    private class Pref<T>(initial: T, private val onWrite: (T) -> Unit) : ReadWriteProperty<Any?, T> {
        private var state by mutableStateOf(initial)
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state = value
            onWrite(value)
        }
    }

    companion object {
        /** 来源预设的出厂值：adb shell、Play 商店。 */
        const val DEFAULT_SOURCES = "com.android.shell\ncom.android.vending"

        /** OPPO 系自带的应用市场，rev 2 起不再预置。 */
        const val HEYTAP_MARKET = "com.heytap.market"

        @Volatile
        private var instance: Settings? = null

        fun get(context: Context): Settings = instance ?: synchronized(this) {
            instance ?: Settings(
                context.applicationContext.getSharedPreferences("installer_settings", Context.MODE_PRIVATE)
            ).also {
                instance = it
                it.seedSourceDefaults()
            }
        }
    }
}
