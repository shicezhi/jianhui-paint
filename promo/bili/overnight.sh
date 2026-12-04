#!/bin/sh
# 过夜重试：每 10 分钟试一次，最多 18 次（约 3 小时）；成功后退出
cd "$(dirname "$0")"
i=1
while [ $i -le 18 ]; do
  if [ -f submitted.json ]; then echo "[$(date +%H:%M)] 已提交，结束"; exit 0; fi
  echo "===== 第 $i 次尝试 $(date +%H:%M:%S) ====="
  ./.venv/bin/python submit_flow.py 2>&1 | sed 's/^/    /'
  if [ -f submitted.json ]; then echo "[$(date +%H:%M)] 提交成功，结束"; exit 0; fi
  i=$((i+1))
  sleep 600
done
echo "[$(date +%H:%M)] 3 小时内未能突破限流，停止"
