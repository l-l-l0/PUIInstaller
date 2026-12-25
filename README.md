# PUIInstaller（个人定制分支）

这是按我个人喜好修改、定制的分支。

改动都是照着我自己的使用习惯和审美来的，**不一定适合别人**，也可能和上游后续的更新对不上。
如果你只是想要一个稳定、通用的安装器，建议直接用原版：

<h2 align="center"><a href="https://github.com/sakurakingfifth-debug/PUIInstaller">上游原版仓库：sakurakingfifth-debug / PUIInstaller</a></h2>

---

**ColorOS ADB 安装确认**

ColorOS 17 把 `adb install` 的确认请求通过厂商广播
`oplus.intent.action.OPLUS_INSTALL_FROM_ADB` 发给当前默认安装器，
而不是直接使用标准 `CONFIRM_INSTALL`。PUI 只接管这一条来源校验、暂存快照和
回执桥接，不维护另一套安装界面：

1. `ColorOsAdbReceiver` 校验厂商签名权限、发送 UID 和当前默认安装器身份，
   只接受 `INSTALL_FROM_ADB` 会话的 `vmdlNNNN.tmp/base.apk`；
2. 系统暂存的 base / split APK 会复制到 PUI 私有缓存并记录 SHA-256；进入正式
   流程前会再次核对文件列表和每个文件的哈希；
3. 校验通过后启动原版 `InstallActivity`，由原版 `InstallController` 和
   `LiveInstallService` 完成后续流程。ADB 安装包与文件管理器、分享或系统会话
   进入的安装包共用同一套确认状态机。

因此「浮窗」「全屏」「实时通知」「浮窗 + 通知」都沿用各自的原版路径：浮窗和全屏
走 `InstallController`，完成确认后也可以交给 `LiveInstallService`。用户自定义的
确认/结果界面、完成通知、打开应用、安装历史、触感、生物识别、实时通知自动安装、
安全模式重试、无签名补签、降级 root 兜底及 split 选择均使用对应原版入口已有的
实现。通过确认页返回、认证失败、黑名单/签名预检失败、安装失败或 Live 通知取消时，
PUI 会向 ColorOS 回传取消并清理私有快照；安装成功后只清理自己的快照，由系统安装
结果结束 ADB 会话。需要高权限才能发送的取消广播在 AOSP/testkey 变体中会通过已有
root 权限回传。

注意：较新的 adb 客户端可能自动采用 Incremental Install，这类安装不会经过
ColorOS 的安装器确认广播。需要确认界面时使用 `adb install --no-incremental`。
ColorOS 也可能跳过由 AOSP testkey 签名的测试目标；测试时请使用普通调试签名或
正式签名 APK。

ADB 输入是系统托管的暂存文件，不是用户选择的本地安装包。原版结果页只有在源文件
仍存在时才显示「删除安装包」，所以即使开启「安装后删除安装包」，ADB 安装也不会
出现删除提示、不会自动删除文件，并且不会改动 ColorOS 的 `vmdlNNNN.tmp` 暂存树。

---

**testOnly 测试包安装**

`AndroidManifest.xml` 里 `android:testOnly="true"` 的包会被系统按 `INSTALL_FAILED_TEST_ONLY` 拒绝，
本安装器从三层放行：

- **会话标志**：写 `SessionParams` 时补 `INSTALL_ALLOW_TEST`（安全模式也只对真正的 testOnly 包补）；
- **签名权限**：清单声明 `android.permission.INSTALL_TEST_ONLY_PACKAGE`（Android 15+ 建会话时
  没有该权限会被 PMS 清掉 `INSTALL_ALLOW_TEST`）；替换系统安装器后沿用原安装器签名即可获得；
- **兜底**：结果收到 `INSTALL_FAILED_TEST_ONLY` 时用 ROOT 执行 `pm install -r -d -t`（分片走
  `pm install-multiple`）；外部会话转交安装的 `pm install` 路径也带 `-t`；
- **核心破解**：`corepatch` 新增 `TestOnlyHook`，在本安装器发起的安装请求上补
  `INSTALL_ALLOW_TEST`，核心破解页有「允许安装 testOnly 测试包」总开关可全局放行。

安装页会为 testOnly 包显示「testOnly 测试包」胶囊。

---

天伞桜
