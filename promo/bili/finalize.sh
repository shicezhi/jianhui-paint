#!/bin/sh
# 早上一条命令收尾：填简介（含仓库链接）→ 切公开 → 发并置顶评论
# 用法: sh finalize.sh <仓库URL>
set -eu
cd "$(dirname "$0")"
REPO="${1:?用法: sh finalize.sh <仓库URL>}"
export PATH=/storage/Users/currentUser/.harmonybrew/bin:$PATH
[ -f submitted.json ] || { echo "还没提交成功，先看 overnight.log"; exit 1; }
echo "==> 更新简介并切公开"
node edit_video.mjs "$REPO" --public
echo "==> 发置顶评论"
node pin_comment.mjs "$REPO"
echo "完成。稿件信息："
cat submitted.json
