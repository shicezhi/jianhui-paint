#!/bin/sh
# release.sh — 发一个新版本：改版本号 → 本地构建验证 → 提交 → 打 tag → 推 CI 自动发 Release
#
# 用法:
#   sh scripts/release.sh 1.1.0            # versionCode 自动 +1
#   sh scripts/release.sh 1.1.0 3          # 指定 versionCode
#   sh scripts/release.sh 1.1.0 --dry-run  # 只看会改什么，不动仓库
set -eu
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
. "$ROOT/tools/env.sh"

VER="${1:?用法: sh scripts/release.sh <版本名 如 1.1.0> [versionCode] [--dry-run]}"
shift
DRY=0
CODE=""
for a in "$@"; do
  case "$a" in
    --dry-run) DRY=1 ;;
    *) CODE="$a" ;;
  esac
done

MANIFEST="tools/manifest.xml"
OLD_CODE=$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' "$MANIFEST" | head -1)
[ -n "$OLD_CODE" ] || { echo "读不到当前 versionCode" >&2; exit 1; }
NEW_CODE="${CODE:-$((OLD_CODE + 1))}"
echo "==> 版本：$OLD_CODE -> $NEW_CODE   名称：$VER"

if [ "$DRY" = "1" ]; then
  echo "[dry-run] 会修改 $MANIFEST 的 versionCode/versionName，重建 expected-manifest.xml，"
  echo "          然后 commit + tag v$VER + push，由 CI 构建并发布 Release。"
  exit 0
fi

# 1) 改清单版本号
sed -i "s/android:versionCode=\"$OLD_CODE\"/android:versionCode=\"$NEW_CODE\"/" "$MANIFEST"
sed -i "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VER\"/" "$MANIFEST"

# 2) 重建 expected-manifest.xml（build.sh 的回归基准）
node tools/axml.js "$MANIFEST" build/gen/AndroidManifest.xml >/dev/null
node tools/axml-parse.js build/gen/AndroidManifest.xml --check > tools/expected-manifest.xml

# 3) 本地构建 + 校验，确认没问题再发
sh tools/build.sh --out "JianhuiPaint.apk" --dist dist
sh verify/check.sh "dist/JianhuiPaint.apk"

# 4) 提交 + 打 tag + 推送（CI 会构建并发 Release）
git add -A
git commit -m "release: v$VER (versionCode $NEW_CODE)"
git tag -f "v$VER"
git push origin main
git push -f origin "v$VER"

echo
echo "已推送 tag v$VER → CI 构建完成后，下载链接会自动指向新版："
echo "  https://github.com/shicezhi/jianhui-paint/releases/latest/download/JianhuiPaint.apk"
