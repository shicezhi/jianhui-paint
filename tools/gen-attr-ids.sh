#!/bin/sh
# gen-attr-ids.sh — 从真实 android.jar 提取 android.R.attr 资源 ID（用 javap，不靠记忆）
#
# 用法: tools/gen-attr-ids.sh [android.jar 路径]
# 输出: tools/attr-ids.json
set -eu

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
. "$ROOT/tools/env.sh"
ANDROID_JAR="${1:-${ANDROID_JAR:-${ANDTOOLS:-$ROOT/.tools}/android-all-14.jar}}"
JAVAP="$JAVA_HOME/bin/javap"

die() { echo "gen-attr-ids: $*" >&2; exit 1; }
[ -x "$JAVAP" ] || die "javap not found at $JAVAP (set JAVA_HOME)"
[ -f "$ANDROID_JAR" ] || die "android jar not found: $ANDROID_JAR"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

"$JAVAP" -constants -cp "$ANDROID_JAR" 'android.R$attr'                          > "$TMP/attrs.txt"
"$JAVAP" -constants -cp "$ANDROID_JAR" 'android.content.pm.ActivityInfo'         > "$TMP/activityinfo.txt"
"$JAVAP" -constants -cp "$ANDROID_JAR" 'android.view.WindowManager$LayoutParams' > "$TMP/layoutparams.txt"

node "$ROOT/tools/gen-attr-ids.js" "$ANDROID_JAR" "$TMP" "$ROOT/tools/attr-ids.json"
