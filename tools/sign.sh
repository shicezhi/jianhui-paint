#!/bin/sh
# sign.sh — 生成签名密钥并用 apksig 对 APK 做 v1+v2 签名，然后立即验签
#
# 用法: tools/sign.sh <input.apk> <output.apk>
# 环境变量: KEYSTORE / KEY_ALIAS / STORE_PASS / KEY_PASS / MIN_SDK / APKSIG_JAR / SKIP_VERIFY
set -eu

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
. "$ROOT/tools/env.sh"
JAVA="$JAVA_HOME/bin/java"
JAVAC="$JAVA_HOME/bin/javac"
KEYTOOL="$JAVA_HOME/bin/keytool"
APKSIG="${APKSIG_JAR:-${ANDTOOLS:-$ROOT/.tools}/apksig-8.5.2.jar}"
KEYSTORE="${KEYSTORE:-$ROOT/build/key.jks}"
KEY_ALIAS="${KEY_ALIAS:-jianhui}"
STORE_PASS="${STORE_PASS:-jianhui123}"
KEY_PASS="${KEY_PASS:-jianhui123}"
MIN_SDK="${MIN_SDK:-24}"
BUILD="$ROOT/build"

die() { echo "sign: $*" >&2; exit 1; }
usage() {
  echo "usage: tools/sign.sh <input.apk> <output.apk>" >&2
  exit 2
}

[ $# -ge 2 ] || usage
IN="$1"
OUT="$2"

[ -x "$JAVA" ] || die "java not found at $JAVA (set JAVA_HOME)"
[ -x "$JAVAC" ] || die "javac not found at $JAVAC"
[ -x "$KEYTOOL" ] || die "keytool not found at $KEYTOOL"
[ -f "$APKSIG" ] || die "apksig jar not found: $APKSIG"
[ -f "$IN" ] || die "input APK not found: $IN"

mkdir -p "$BUILD/signer" "$(dirname "$OUT")"

# 1) keystore（RSA 2048，30 年有效期，只生成一次）
if [ ! -f "$KEYSTORE" ]; then
  echo "sign: generating keystore $KEYSTORE"
  "$KEYTOOL" -genkeypair \
    -keystore "$KEYSTORE" \
    -alias "$KEY_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10950 \
    -storetype JKS \
    -storepass "$STORE_PASS" -keypass "$KEY_PASS" \
    -dname "CN=JianHui Paint, OU=JianHui, O=JianHui, L=Beijing, ST=Beijing, C=CN" \
    -noprompt >/dev/null
fi

# 2) 编译 Signer/Verify（很小，每次编译保证源码即产物）
"$JAVAC" -encoding UTF-8 -d "$BUILD/signer" -cp "$APKSIG" \
  "$ROOT/tools/Signer.java" "$ROOT/tools/Verify.java"

# 3) 签名
"$JAVA" -cp "$BUILD/signer:$APKSIG" Signer \
  "$IN" "$OUT" "$KEYSTORE" "$KEY_ALIAS" "$STORE_PASS" "$KEY_PASS" "$MIN_SDK"

# 4) 验签
if [ "${SKIP_VERIFY:-0}" != "1" ]; then
  "$JAVA" -cp "$BUILD/signer:$APKSIG" Verify "$OUT" "$MIN_SDK"
fi
