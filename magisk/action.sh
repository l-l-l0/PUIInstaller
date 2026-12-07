#!/system/bin/sh
# 模块卡片上的「执行」按钮：直接打开安装器本体。
#
# KernelSU / APatch 里的模块卡会调这个脚本（Magisk 也有 action 按钮，
# 但要在管理器里手动点）。安装器被禁用或没装时给出提示，而不是静默失败。
#
# 现在有两个包名版本，install.conf 里记着这次模块接管了哪些包，
# 按顺序找第一个真的装着的打开。
MODDIR=${0%/*}
CONF="$MODDIR/install.conf"

opened=0

open_one() {
    opkg="$1"
    pm path "$opkg" >/dev/null 2>&1 || return 1

    # 优先走主 Activity；个别 ROM 上被停用时退回桌面别名
    if am start -n "$opkg/com.panl.installer.ui.MainActivity" >/dev/null 2>&1; then
        return 0
    fi
    am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \
        -n "$opkg/com.panl.installer.ui.LauncherAlias" >/dev/null 2>&1
}

if [ -f "$CONF" ]; then
    while IFS='|' read -r pkg apk target mode; do
        case "$pkg" in
            ''|'#'*) continue ;;
        esac
        if open_one "$pkg"; then
            opened=1
            echo "已打开安装器：$pkg"
            break
        fi
    done < "$CONF"
else
    for pkg in com.android.packageinstaller com.google.android.packageinstaller; do
        if open_one "$pkg"; then
            opened=1
            echo "已打开安装器：$pkg"
            break
        fi
    done
fi

if [ "$opened" != "1" ]; then
    echo "安装器本体没有安装，请先安装 PUIInstaller APK"
    exit 1
fi

grep '^version=' "$MODDIR/module.prop" 2>/dev/null
exit 0
