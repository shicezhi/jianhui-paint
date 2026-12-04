#!/bin/sh
# publish-github.sh — 一把梭：填用户名 → 替换占位符 → 提交 → 配 remote → push
#
# 用法:
#   sh scripts/publish-github.sh <你的GitHub用户名> [仓库名，默认 jianhui-paint]
#
# 会做的事：
#   1. 把 README / 徽章里的 shicezhi 换成你的用户名
#   2. 生成一次提交（如果内容有变化）
#   3. 配置 origin 并 push main
# 需要先在本机完成 GitHub 认证（HTTPS 用 PAT，或已配好 SSH key）。
set -eu

[ $# -ge 1 ] || { echo "用法: sh scripts/publish-github.sh <GitHub用户名> [仓库名]" >&2; exit 2; }
GH_USER="$1"
REPO="${2:-jianhui-paint}"

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

command -v git >/dev/null 2>&1 || { echo "找不到 git" >&2; exit 1; }

# 1) 替换占位符
if grep -rl "shicezhi" . --exclude-dir=.git 2>/dev/null | grep -q .; then
  echo "==> 替换 shicezhi -> $GH_USER"
  grep -rl "shicezhi" . --exclude-dir=.git | while read -r f; do
    sed -i "s/shicezhi/$GH_USER/g" "$f"
    echo "    $f"
  done
else
  echo "==> 没有占位符需要替换（可能已经填过）"
fi

# 2) 提交
if [ -n "$(git status --porcelain)" ]; then
  git add -A
  git commit -q -m "docs: 填入仓库地址（$GH_USER/$REPO）"
  echo "==> 已提交"
else
  echo "==> 工作区没有变化"
fi

# 3) remote + push
URL="git@github.com:$GH_USER/$REPO.git"   # 用 SSH（HTTPS 需要额外凭据）
if git remote get-url origin >/dev/null 2>&1; then
  echo "==> origin 已存在：$(git remote get-url origin)"
  git remote set-url origin "$URL"
else
  git remote add origin "$URL"
fi
CURRENT_BRANCH="$(git branch --show-current)"
echo "==> 推送到 $URL ($CURRENT_BRANCH)"
git push -u origin "$CURRENT_BRANCH"

echo
echo "完成。下一步发 Release，让用户能下载 APK："
echo "  git tag v1.0.0 && git push origin v1.0.0      # 触发 CI 自动发版（用 CI 签名）"
echo "  或到网页 Releases 手动上传 dist/JianhuiPaint-1.0.apk（用本地签名，推荐）"
