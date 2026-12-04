#!/bin/sh
# build.sh — 一条命令完成：javac -> d8 -> AXML 清单 -> ZIP 打包 -> v1+v2 签名 -> dist/
#
# 用法:
#   tools/build.sh [--src DIR] [--out NAME] [--dist DIR] [--manifest FILE] [--min-sdk N]
#
# 默认: src=src, out=jianhui-paint.apk, dist=dist, manifest=tools/manifest.xml, min-sdk=24
# 工具链 hello-world:
#   tools/build.sh --src tools/hello/src --out hello.apk --dist build
set -eu

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
. "$ROOT/tools/env.sh"
JAVA="$JAVA_HOME/bin/java"
JAVAC="$JAVA_HOME/bin/javac"
[ -n "${ANDTOOLS:-}" ] || { echo "build: 找不到构建依赖，先执行 sh tools/fetch-deps.sh" >&2; exit 1; }
ANDROID_JAR="${ANDROID_JAR:-$ANDTOOLS/android-all-14.jar}"
R8_JAR="${R8_JAR:-$ANDTOOLS/r8-8.5.35.jar}"
APKSIG="${APKSIG_JAR:-$ANDTOOLS/apksig-8.5.2.jar}"
BUILD="$ROOT/build"

SRC="$ROOT/src"
OUT_NAME="jianhui-paint.apk"
DIST="$ROOT/dist"
MANIFEST="$ROOT/tools/manifest.xml"
MIN_SDK=24
VERIFY_MANIFEST=1

die() { echo "build: $*" >&2; exit 1; }
usage() {
  cat <<'EOF'
usage: tools/build.sh [options]
  --src DIR        Java 源码目录（默认 src）
  --out NAME       输出 APK 文件名（默认 jianhui-paint.apk）
  --dist DIR       输出目录（默认 dist）
  --manifest FILE  清单 XML 源文件（默认 tools/manifest.xml）
  --min-sdk N      d8/apksig 的 min API（默认 24）
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --src)       SRC="$2"; shift 2 ;;
    --out)       OUT_NAME="$2"; shift 2 ;;
    --dist)      DIST="$2"; shift 2 ;;
    --manifest)  MANIFEST="$2"; VERIFY_MANIFEST=0; shift 2 ;;
    --min-sdk)   MIN_SDK="$2"; shift 2 ;;
    -h|--help)   usage; exit 0 ;;
    *)           die "unknown argument: $1" ;;
  esac
done

# 相对路径按仓库根目录解析
case "$SRC" in /*) ;; *) SRC="$ROOT/$SRC" ;; esac
case "$DIST" in /*) ;; *) DIST="$ROOT/$DIST" ;; esac
case "$MANIFEST" in /*) ;; *) MANIFEST="$ROOT/$MANIFEST" ;; esac

[ -x "$JAVA" ]        || die "java not found at $JAVA (set JAVA_HOME)"
[ -x "$JAVAC" ]       || die "javac not found at $JAVAC (set JAVA_HOME)"
[ -f "$ANDROID_JAR" ] || die "android jar not found: $ANDROID_JAR"
[ -f "$R8_JAR" ]      || die "r8 jar not found: $R8_JAR"
[ -f "$APKSIG" ]      || die "apksig jar not found: $APKSIG"
[ -d "$SRC" ]         || die "source dir not found: $SRC"
[ -f "$MANIFEST" ]    || die "manifest not found: $MANIFEST"

echo "== build: java $("$JAVA" -version 2>&1 | head -n 1)"
echo "== build: src=$SRC out=$DIST/$OUT_NAME minSdk=$MIN_SDK"

# 0) 属性资源 ID（javap 提取；缺失或 android.jar 更新时重建）
if [ ! -f "$ROOT/tools/attr-ids.json" ] || [ "$ANDROID_JAR" -nt "$ROOT/tools/attr-ids.json" ]; then
  sh "$ROOT/tools/gen-attr-ids.sh" "$ANDROID_JAR"
fi

# 1) 清理中间产物
rm -rf "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen" "$DIST"

# 2) javac（API 34 的 android.jar 作为 classpath，字节码 release 11）
find "$SRC" -type f -name '*.java' | sort > "$BUILD/sources.txt"
[ -s "$BUILD/sources.txt" ] || die "no .java files under $SRC"
echo "== build: javac ($(wc -l < "$BUILD/sources.txt" | tr -d ' ') files)"
# shellcheck disable=SC2046
"$JAVAC" --release 11 -encoding UTF-8 -cp "$ANDROID_JAR" -d "$BUILD/classes" \
  $(cat "$BUILD/sources.txt")

# 3) d8 -> classes.dex
find "$BUILD/classes" -type f -name '*.class' | sort > "$BUILD/classes.txt"
[ -s "$BUILD/classes.txt" ] || die "javac produced no .class files"
echo "== build: d8 ($(wc -l < "$BUILD/classes.txt" | tr -d ' ') classes)"
# shellcheck disable=SC2046
"$JAVA" -cp "$R8_JAR" com.android.tools.r8.D8 \
  --min-api "$MIN_SDK" --lib "$ANDROID_JAR" --output "$BUILD/dex" \
  $(cat "$BUILD/classes.txt")
[ -f "$BUILD/dex/classes.dex" ] || die "d8 did not produce classes.dex"

# 4) AXML 清单
node "$ROOT/tools/axml.js" "$MANIFEST" "$BUILD/gen/AndroidManifest.xml"

# 4b) 启动图标 + resources.arsc（无 aapt2，全部手写生成）
echo "== build: icon + resources.arsc"
node "$ROOT/tools/mkicon.js" "$BUILD/gen/res/mipmap/ic_launcher.png" 192
node "$ROOT/tools/resgen.js" --out "$BUILD/gen/resources.arsc" \
  --package com.jianhui.paint --type mipmap --key ic_launcher \
  --path res/mipmap/ic_launcher.png

# 5) ZIP 打包（resources.arsc 必须 STORED 且 4 字节对齐，与 zipalign 的产物一致）
node "$ROOT/tools/apkpack.js" \
  --out "$BUILD/unsigned.apk" \
  --manifest "$BUILD/gen/AndroidManifest.xml" \
  --dex "$BUILD/dex/classes.dex" \
  --aligned "resources.arsc=$BUILD/gen/resources.arsc" \
  --entry "res/mipmap/ic_launcher.png=$BUILD/gen/res/mipmap/ic_launcher.png"

# 6) 签名 + 验签（sign.sh 内部调用 apksig ApkVerifier）
sh "$ROOT/tools/sign.sh" "$BUILD/unsigned.apk" "$DIST/$OUT_NAME"

# 7) 独立校验：ZIP 完整性 + 清单解码
echo "== build: verify zip"
unzip -t "$DIST/$OUT_NAME" > "$BUILD/unzip-test.txt" || die "unzip -t failed (see $BUILD/unzip-test.txt)"
tail -n 1 "$BUILD/unzip-test.txt"
unzip -l "$DIST/$OUT_NAME"

echo "== build: verify manifest"
node "$ROOT/tools/axml-parse.js" "$BUILD/gen/AndroidManifest.xml" --check \
  > "$BUILD/gen/manifest.decoded.xml"
if [ "$VERIFY_MANIFEST" = "1" ]; then
  diff -u "$ROOT/tools/expected-manifest.xml" "$BUILD/gen/manifest.decoded.xml" \
    || die "decoded manifest does not match tools/expected-manifest.xml"
  echo "manifest: matches tools/expected-manifest.xml"
fi

# 8) 汇总
echo "== build: done"
ls -l "$DIST/$OUT_NAME"
if command -v sha256sum >/dev/null 2>&1; then
  sha256sum "$DIST/$OUT_NAME" | awk '{print "sha256: " $1}'
else
  shasum -a 256 "$DIST/$OUT_NAME" | awk '{print "sha256: " $1}'
fi
echo "apk: $DIST/$OUT_NAME"
