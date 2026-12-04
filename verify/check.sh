#!/bin/sh
# Independent manifest + dex verification for jianhui-paint.
# Three different implementations must agree, so an encoder bug cannot hide:
#   1) Google's own binary-resources parser (ground truth, same code apkanalyzer uses)
#   2) captain's from-spec Node decoder (verify/axml_decode.js)
#   3) structural invariants (verify/axml_invariants.js)
#
# usage: sh verify/check.sh [manifest] [apk]
set -u
HERE=$(cd "$(dirname "$0")" && pwd)
PROJ=$(dirname "$HERE")
. "$PROJ/tools/env.sh"
JARS="${ANDTOOLS:-$PROJ/.tools}"
export JAVA_HOME PATH

# Accept either "check.sh <manifest> [apk]" or "check.sh <apk>" - when an APK is
# given, the manifest is pulled out of it so acceptance tests the real artifact.
EXTRACT_DIR=""
case "${1:-}" in
  *.apk)
    APK=$1
    EXTRACT_DIR=$(mktemp -d)
    unzip -o -q "$APK" AndroidManifest.xml -d "$EXTRACT_DIR" || { echo "cannot extract manifest from $APK"; exit 1; }
    MANIFEST="$EXTRACT_DIR/AndroidManifest.xml"
    ;;
  *) MANIFEST=${1:-$PROJ/build/AndroidManifest.xml}; APK=${2:-} ;;
esac
fail=0

echo "=============================================================="
echo "1) Google ground-truth decoder: $MANIFEST"
echo "=============================================================="
if [ ! -d "$HERE/out" ]; then
  "$JAVA_HOME/bin/javac" --release 11 -encoding UTF-8 -cp "$JARS/binary-resources.jar:$JARS/guava.jar" -d "$HERE/out" \
    "$HERE/AxmlGroundTruth.java" "$HERE/ResGroundTruth.java" || fail=1
fi
"$JAVA_HOME/bin/java" -cp "$HERE/out:$JARS/binary-resources.jar:$JARS/guava.jar" AxmlGroundTruth "$MANIFEST" \
  expect:manifest/package=com.jianhui.paint \
  expect:manifest/versionCode=1 \
  expect:manifest/versionName=1.0 \
  expect:uses-sdk/minSdkVersion=24 \
  expect:uses-sdk/targetSdkVersion=34 \
  expect:application/label=简绘 \
  expect:application/icon=0x7f010000/REFERENCE \
  expect:application/allowBackup=false \
  expect:application/hardwareAccelerated=true \
  expect:application/resizeableActivity=true \
  expect:activity/name=.MainActivity \
  expect:activity/exported=true \
  expect:!activity/screenOrientation \
  expect:activity/configChanges=4000 \
  expect:activity/windowSoftInputMode=16 \
  expect:action/name=android.intent.action.MAIN \
  expect:category/name=android.intent.category.LAUNCHER || fail=1

echo
echo "=============================================================="
echo "2) captain Node decoder"
echo "=============================================================="
node "$HERE/axml_decode.js" "$MANIFEST" || fail=1

echo
echo "=============================================================="
echo "3) structural invariants"
echo "=============================================================="
node "$HERE/axml_invariants.js" "$MANIFEST" || fail=1

if [ -n "$APK" ]; then
  echo
  echo "=============================================================="
  echo "4) APK contents: $APK"
  echo "=============================================================="
  unzip -l "$APK" || fail=1
  unzip -t "$APK" >/dev/null 2>&1 && echo "zip integrity: OK" || { echo "FAIL zip integrity"; fail=1; }
  tmp=$(mktemp -d)
  unzip -o -q "$APK" classes.dex -d "$tmp" || fail=1
  [ -f "$tmp/classes.dex" ] && node "$HERE/dex_classes.js" "$tmp/classes.dex" || fail=1
  rm -rf "$tmp"

  echo
  echo "=============================================================="
  echo "5) ZIP alignment (Android 要求 resources.arsc 未压缩且 4 字节对齐)"
  echo "=============================================================="
  node "$HERE/zipalign_check.js" "$APK" || fail=1

  echo
  echo "=============================================================="
  echo "6) resources.arsc 真值解析（Google binary-resources）"
  echo "=============================================================="
  tmp=$(mktemp -d)
  if unzip -o -q "$APK" resources.arsc -d "$tmp" 2>/dev/null && [ -f "$tmp/resources.arsc" ]; then
    "$JAVA_HOME/bin/java" -cp "$HERE/out:$JARS/binary-resources.jar:$JARS/guava.jar" ResGroundTruth \
      "$tmp/resources.arsc" expectId=0x7f010000 expectPath=res/mipmap/ic_launcher.png || fail=1
    node "$HERE/chunks_aligned.js" "$tmp/resources.arsc" || fail=1
    unzip -o -q "$APK" res/mipmap/ic_launcher.png -d "$tmp" 2>/dev/null
    if [ -f "$tmp/res/mipmap/ic_launcher.png" ]; then
      node -e '
        const fs=require("fs");const b=fs.readFileSync(process.argv[1]);
        const ok=b.subarray(0,8).equals(Buffer.from([0x89,0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a]));
        const w=b.readUInt32BE(16), h=b.readUInt32BE(20);
        console.log((ok?`ok   icon PNG valid, ${w}x${h}`:"FAIL icon is not a PNG"));
        process.exit(ok && w>0 && h>0 ? 0 : 1);' "$tmp/res/mipmap/ic_launcher.png" || fail=1
    else
      echo "FAIL res/mipmap/ic_launcher.png missing from APK"; fail=1
    fi
  else
    echo "note: APK has no resources.arsc"
  fi
  rm -rf "$tmp"

  echo
  echo "=============================================================="
  echo "7) 严格 AXML 解析（apktool 的 AOSP 派解析器，能抓 Google Java 版会容忍的错位）"
  echo "=============================================================="
  if [ -f "$JARS/apktool-2.10.0.jar" ]; then
    tmp=$(mktemp -d)
    if "$JAVA_HOME/bin/javac" --release 11 -cp "$JARS/apktool-2.10.0.jar" -d "$tmp" "$HERE/AxmlStrict.java" 2>/dev/null; then
      # apktool 解析引用型属性时会因其自带的 framework 表缺失而打印日志，这里只保留我们自己的输出
      "$JAVA_HOME/bin/java" -cp "$tmp:$JARS/apktool-2.10.0.jar" AxmlStrict "$MANIFEST" 2>"$tmp/err.txt" || { fail=1; tail -5 "$tmp/err.txt"; }
    else
      echo "note: 无法编译 AxmlStrict.java，跳过"
    fi
    rm -rf "$tmp"
  else
    echo "note: $JARS/apktool-2.10.0.jar 不存在，跳过严格解析"
  fi
fi

if [ -n "$EXTRACT_DIR" ]; then rm -rf "$EXTRACT_DIR"; fi

echo
if [ "$fail" -eq 0 ]; then echo "RESULT: PASS"; else echo "RESULT: FAIL"; fi
exit "$fail"
