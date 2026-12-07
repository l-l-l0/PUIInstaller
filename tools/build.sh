#!/usr/bin/env bash
# 构建 → 对齐 → AOSP testkey 签名。
#
# 从 3.8.7x 起一次构建出两个包名的 APK，互不影响：
#   com.android.packageinstaller          → out/PUIInstaller-<versionName>-<versionCode>.apk
#   com.google.android.packageinstaller   → out/PUIInstaller-google-<versionName>-<versionCode>.apk
#
# 为什么必须用 testkey：AOSP / 部分 ROM 上的系统安装器就是用它签的，签名不一致的包
# 无法作为系统应用更新安装（会报签名冲突）。ColorOS 的 Google 安装器是 OEM 自己
# 重新签的，模块覆盖（mount/bind）走的是系统扫描路径、不校验签名，所以同一把
# testkey 也能用；但 pm install 覆盖那种 OEM 包会失败，脚本里已避开。
set -euo pipefail

cd "$(dirname "$0")/.."

export JAVA_HOME="${JAVA_HOME:-/c/Users/sakur/.jdks/jbr-21.0.11}"
SDK="${ANDROID_SDK_ROOT:-/c/Users/sakur/AppData/Local/Android/Sdk}"
BT="$SDK/build-tools/36.0.0"
KEYS="${KEYS_DIR:-/d/APK/keys}"

VERSION=$(grep -oP 'versionName = "\K[^"]+' composeApp/build.gradle.kts)
CODE=$(grep -oP 'versionCode = \K\d+' composeApp/build.gradle.kts)
OUT_AOSP="out/PUIInstaller-${VERSION}-${CODE}.apk"
OUT_GOOGLE="out/PUIInstaller-google-${VERSION}-${CODE}.apk"
mkdir -p out

# 密钥必须存在，缺了就直接停 —— 不然会签出一个「能装但签名不对」的包
for f in testkey.pk8 testkey.x509.pem; do
  [ -f "$KEYS/$f" ] || { echo "缺少签名密钥：$KEYS/$f" >&2; exit 1; }
done

EXPECTED=$(grep -v '^#' tools/expected-cert.txt | tr -d ' \r\n' | tr 'A-F' 'a-f')

# ── 签名自检 ───────────────────────────────────────────────────────────────
# 每次构建都把证书指纹打出来，并和仓库里的 tools/expected-cert.txt 比对。
# 之前踩过「签名不对」：包能装、但和系统安装器签名冲突，更新时才发现。
verify_apk() {
  local apk="$1"
  local verify signer v3
  verify=$("$BT/apksigner.bat" verify -v --print-certs "$apk" 2>&1 || true)
  signer=$(echo "$verify" | grep -m1 "certificate SHA-256 digest" | sed 's/.*digest: *//' | tr -d '\r' | tr 'A-F' 'a-f')
  # minSdk 34 时 apksigner 只签 v3（v1/v2 是给老系统用的，不开也没问题；
  # 之前的 3.7.x 也都是 v3-only，设备上验证过能覆盖安装）
  v3=$(echo "$verify" | grep -c "Verified using v3 scheme (APK Signature Scheme v3): true" || true)

  if [ -z "$signer" ]; then
    echo "签名自检失败：读不出签名证书指纹（$apk）" >&2
    echo "$verify" | head -5 >&2
    exit 1
  fi
  if [ "$signer" != "$EXPECTED" ]; then
    echo "签名不一致！（$apk）" >&2
    echo "  本次: $signer" >&2
    echo "  期望: $EXPECTED（tools/expected-cert.txt）" >&2
    echo "  设备上的系统安装器是 testkey 签的，签名不一致会导致覆盖安装失败。" >&2
    exit 1
  fi
  if [ "$v3" -lt 1 ]; then
    echo "签名方案缺失：v3=$v3（minSdk 34 至少要 APK Signature Scheme v3，$apk）" >&2
    exit 1
  fi

  # 16 KB 页对齐自检：不通过就别交付
  if ! "$BT/zipalign.exe" -c -P 16 -v 4 "$apk" > /dev/null 2>&1; then
    echo "16 KB alignment: FAILED（$apk）" >&2
    exit 1
  fi

  echo "  signer: testkey ${signer:0:16}…  v3 ✓  16 KB alignment ✓"
}

# ── 单个变体：构建 → 对齐 → 签名 → 自检 ──────────────────────────────────
build_variant() {
  local variant="$1" out="$2"
  local label
  case "$variant" in
    google) label="com.google.android.packageinstaller" ;;
    *)      label="com.android.packageinstaller" ;;
  esac

  echo "==> $label ($variant)"
  ./gradlew :composeApp:assembleRelease -PpuiVariant="$variant" --console=plain -q

  # -P 16：按 16 KB 页对齐（16 KB 页设备上未压缩的 .so 必须落在 16 KB 边界，
  # 否则装得上但一加载就崩）。旧的 -p 4 只保证 4 KB。
  "$BT/zipalign.exe" -f -P 16 4 \
    composeApp/build/outputs/apk/release/composeApp-release.apk \
    out/aligned.apk

  "$BT/apksigner.bat" sign \
    --key "$KEYS/testkey.pk8" \
    --cert "$KEYS/testkey.x509.pem" \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --v3-signing-enabled true \
    --v4-signing-enabled false \
    --out "$out" \
    out/aligned.apk

  rm -f out/aligned.apk
  verify_apk "$out"
  echo "APK: $out"
  echo
}

build_variant aosp   "$OUT_AOSP"
build_variant google "$OUT_GOOGLE"

echo "全部完成："
echo "  $OUT_AOSP"
echo "  $OUT_GOOGLE"
