#!/bin/sh
# fetch-deps.sh — 下载构建与校验所需的 jar 到 .tools/（或用 ANDTOOLS 指定目录）。
#
# 默认从 Maven Central / Google Maven 拉取；国内网络可设置镜像：
#   MAVEN_MIRROR=https://maven.aliyun.com/repository/central
#   GOOGLE_MIRROR=https://maven.aliyun.com/repository/google
#
# 用法: sh tools/fetch-deps.sh [--verify]
set -eu
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TARGET="${ANDTOOLS:-$ROOT/.tools}"
MAVEN_MIRROR="${MAVEN_MIRROR:-https://repo1.maven.org/maven2}"
GOOGLE_MIRROR="${GOOGLE_MIRROR:-https://dl.google.com/dl/android/maven2}"
WITH_VERIFY=0
[ "${1:-}" = "--verify" ] && WITH_VERIFY=1

mkdir -p "$TARGET"

fetch() { # name url
  if [ -f "$TARGET/$1" ]; then
    echo "  ok      $1（已存在）"
    return 0
  fi
  echo "  fetch   $1"
  if ! curl -fsSL --retry 3 -o "$TARGET/$1.part" "$2"; then
    rm -f "$TARGET/$1.part"
    echo "下载失败：$2" >&2
    echo "可换镜像重试，例如：" >&2
    echo "  MAVEN_MIRROR=https://maven.aliyun.com/repository/central \\" >&2
    echo "  GOOGLE_MIRROR=https://maven.aliyun.com/repository/google sh tools/fetch-deps.sh" >&2
    return 1
  fi
  mv "$TARGET/$1.part" "$TARGET/$1"
}

echo "下载构建依赖到 $TARGET"
fetch android-all-14.jar \
  "$MAVEN_MIRROR/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar"
fetch r8-8.5.35.jar \
  "$GOOGLE_MIRROR/com/android/tools/r8/8.5.35/r8-8.5.35.jar"
fetch apksig-8.5.2.jar \
  "$GOOGLE_MIRROR/com/android/tools/build/apksig/8.5.2/apksig-8.5.2.jar"

if [ "$WITH_VERIFY" = "1" ]; then
  echo "下载校验依赖"
  fetch binary-resources.jar \
    "$GOOGLE_MIRROR/com/android/tools/apkparser/binary-resources/32.6.0-alpha08/binary-resources-32.6.0-alpha08.jar"
  fetch guava.jar "$MAVEN_MIRROR/com/google/guava/guava/33.7.2-jre/guava-33.7.2-jre.jar"
  fetch apktool-2.10.0.jar "$MAVEN_MIRROR/org/apktool/apktool-cli/2.10.0/apktool-cli-2.10.0.jar"
fi

echo "完成。ANDTOOLS=$TARGET"
