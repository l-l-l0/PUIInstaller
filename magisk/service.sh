#!/system/bin/sh
# 开机完成后的自愈（纯 mount 方案，不碰 pm install）。
#
# 1) 先把 APK 重新挂到系统安装器路径（post-fs-data.sh 幂等执行）。
#    late-load 模式有时只跑到 service 阶段，这里补一刀，保证挂载一定在。
# 2) 入口组件自愈：选择器能列出「安装器」，点下去却是
#      Unable to find explicit activity class {<pkg>/com.panl.installer.ui.InstallActivity}
#    原因是某些「接管安装 / 静默安装」的工具（爱玩机工具箱之类）或 LSPosed 模块把
#    组件禁用了。禁用状态按组件名记在 user state 里，卸载重装、重刷模块都不会清掉，
#    只能显式 enable。这里对 install.conf 里的每个包名都做一遍。
MODDIR=${0%/*}
STORE=/data/adb/pui_installer
CONF="$MODDIR/install.conf"
LOG="$STORE/service.log"

(
    # late-load 模式下如果只跑到了 service 阶段，这里把挂载再补一遍（幂等）
    [ -f "$MODDIR/post-fs-data.sh" ] && sh "$MODDIR/post-fs-data.sh" >/dev/null 2>&1

    i=0
    while [ "$i" -lt 90 ]; do
        if pm path android >/dev/null 2>&1; then
            break
        fi
        sleep 2
        i=$((i + 1))
    done

    [ -f "$CONF" ] || exit 0
    mkdir -p "$STORE" 2>/dev/null
    : > "$LOG" 2>/dev/null

    while IFS='|' read -r pkg apk target mode; do
        case "$pkg" in
            ''|'#'*) continue ;;
        esac

        pm path "$pkg" >/dev/null 2>&1 || continue

        pm enable --user 0 "$pkg/com.panl.installer.ui.InstallActivity" >/dev/null 2>&1
        pm enable --user 0 "$pkg/com.panl.installer.ui.UninstallActivity" >/dev/null 2>&1
        echo "$pkg: components checked ($mode)" >> "$LOG"
    done < "$CONF"
) &
