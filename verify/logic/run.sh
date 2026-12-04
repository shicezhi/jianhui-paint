#!/bin/sh
# Compile the android-free core of 简绘 on a plain JVM and run the real logic tests.
# usage: sh verify/logic/run.sh
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
PROJ=$(cd "$HERE/../.." && pwd)
. "$PROJ/tools/env.sh"
export JAVA_HOME PATH
ANDROID_JAR="${ANDROID_JAR:-${ANDTOOLS:-$PROJ/.tools}/android-all-14.jar}"

OUT="$PROJ/build/logic-test"
rm -rf "$OUT"
mkdir -p "$OUT"

# Only classes that are genuinely android-free may be compiled without android.jar;
# if one of them starts importing android.* this fails loudly, which is useful.
javac --release 11 -encoding UTF-8 -d "$OUT" \
  "$PROJ/src/com/jianhui/paint/ColorUtil.java" \
  "$PROJ/src/com/jianhui/paint/MiniJson.java" \
  "$PROJ/src/com/jianhui/paint/Brush.java" \
  "$HERE/LogicTest.java"

java -cp "$OUT" com.jianhui.paint.LogicTest

# ProjectCodec 的 JSON 半部分在 JVM 上实跑（它只依赖 MiniJson/常量，不触碰 android 类型）,
# 用来验证"保存/打开作品"的真实落盘格式；android.jar 只在编译期出现，运行期不在 classpath 上。
CODEC="$PROJ/build/codec-test"
rm -rf "$CODEC"; mkdir -p "$CODEC"
javac --release 11 -encoding UTF-8 \
  -cp "$ANDROID_JAR" \
  -d "$CODEC" \
  "$PROJ/src/com/jianhui/paint/"*.java "$HERE/CodecTest.java"
java -cp "$CODEC" CodecTest
