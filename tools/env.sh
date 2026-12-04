#!/bin/sh
# env.sh — 统一解析工具链路径（JAVA_HOME / ANDTOOLS），其它脚本 source 它即可。
# 不依赖任何本机绝对路径；找不到时给出可执行的修复命令。
set -u

_ENV_ROOT=$(cd "$(dirname "$0")/.." && pwd)

# ---- JDK 17 ----
if [ -z "${JAVA_HOME:-}" ]; then
  if command -v javac >/dev/null 2>&1; then
    _javac=$(command -v javac)
    JAVA_HOME=$(cd "$(dirname "$_javac")/.." && pwd)
  fi
fi
if [ -z "${JAVA_HOME:-}" ]; then
  for _cand in \
    "$HOME/.harmonybrew/opt/openjdk@17" \
    "/storage/Users/currentUser/.harmonybrew/opt/openjdk@17" \
    "/usr/lib/jvm/java-17-openjdk-amd64" \
    "/usr/lib/jvm/java-17-openjdk" \
    "/opt/homebrew/opt/openjdk@17" \
    "/usr/local/opt/openjdk@17" \
    "/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home"; do
    if [ -x "$_cand/bin/javac" ]; then JAVA_HOME="$_cand"; break; fi
  done
fi
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  echo "env.sh: 需要 JDK 17。请先安装 OpenJDK 17，然后 export JAVA_HOME=<jdk目录>" >&2
  exit 1
fi
export JAVA_HOME
PATH="$JAVA_HOME/bin:$PATH"
export PATH

# ---- 构建用 jar（android-all / r8 / apksig）----
if [ -z "${ANDTOOLS:-}" ]; then
  if [ -f "$_ENV_ROOT/.tools/android-all-14.jar" ]; then
    ANDTOOLS="$_ENV_ROOT/.tools"
  elif [ -f "$HOME/.cache/andtools/android-all-14.jar" ]; then
    ANDTOOLS="$HOME/.cache/andtools"
  elif [ -f "/storage/Users/currentUser/.cache/andtools/android-all-14.jar" ]; then
    ANDTOOLS="/storage/Users/currentUser/.cache/andtools"
  fi
fi
export ANDTOOLS
