# 简绘 APK 构建工具链（无 Android SDK / HarmonyOS aarch64）

本目录是一套**从零实现**的 Android APK 构建链：不依赖 Android SDK、build-tools、gradle、aapt，
也不依赖系统 `zip`/`bash`。输入纯 Java 源码，输出已签名（v1+v2+v3）可安装 APK。

## 1. 环境与依赖

* HarmonyOS aarch64，类 Linux ABI；**系统没有 bash**，只有 `/bin/sh`（toybox/mksh），
  所以所有脚本都是 POSIX `sh`，用 `sh tools/xxx.sh` 或直接 `./tools/xxx.sh` 执行。
* JDK 17（Harmonybrew，含 java/javac/keytool/javap）：
  `/storage/Users/currentUser/.harmonybrew/opt/openjdk@17`
  **默认 PATH 里没有 java**，脚本内部已显式 `export JAVA_HOME`。
* Node.js（>= 18，实测 v26.10.0）。
* `unzip`（只用于校验 ZIP 完整性，打包本身由 node 实现）。

工具 jar（固定位置，无需下载）：

| 文件 | 用途 |
| --- | --- |
| `/storage/Users/currentUser/.cache/andtools/android-all-14.jar` | API 34 `android.jar`；javac 的 `-cp`、d8 的 `--lib`、javap 取属性 ID |
| `/storage/Users/currentUser/.cache/andtools/r8-8.5.35.jar` | D8 入口 `com.android.tools.r8.D8` |
| `/storage/Users/currentUser/.cache/andtools/apksig-8.5.2.jar` | `com.android.apksig.ApkSigner` / `ApkVerifier` |

可用环境变量覆盖：`JAVA_HOME`、`ANDTOOLS`、`ANDROID_JAR`、`R8_JAR`、`APKSIG_JAR`、`MIN_SDK`、
`KEYSTORE`、`KEY_ALIAS`、`STORE_PASS`、`KEY_PASS`。

## 2. 一键构建

```sh
cd /storage/Users/currentUser/Desktop/插件/jianhui-paint
sh tools/build.sh
```

产物：`dist/jianhui-paint.apk`（已签名，可直接安装）。

参数：

```
--src DIR        Java 源码目录（默认 src）
--out NAME       输出 APK 文件名（默认 jianhui-paint.apk）
--dist DIR       输出目录（默认 dist）
--manifest FILE  清单 XML 源文件（默认 tools/manifest.xml）
--min-sdk N      d8 / 签名 min API（默认 24）
-h, --help       帮助
```

工具链自检（hello-world，验证整条链路）：

```sh
sh tools/build.sh --src tools/hello/src --out hello.apk --dist build
```

产物：`build/hello.apk`（实测 `Verify: result=PASS`，退出码 0）。

`build.sh` 的完整流水线：

1. `tools/gen-attr-ids.sh` — 用 `javap -constants` 从真实 android.jar 提取属性资源 ID（缺文件时自动跑）。
2. `javac --release 11 -encoding UTF-8 -cp android-all-14.jar -d build/classes`。
3. `java -cp r8-8.5.35.jar com.android.tools.r8.D8 --min-api 24 --lib android-all-14.jar --output build/dex`。
4. `node tools/axml.js` — 把 `tools/manifest.xml` 编译成 `build/gen/AndroidManifest.xml`（二进制 AXML）。
5. `node tools/apkpack.js` — 打 ZIP（deflate + CRC32），得 `build/unsigned.apk`。
6. `sh tools/sign.sh` — 签名（v1+v2+v3）并立即用 apksig `ApkVerifier` 验签。
7. 校验：`unzip -t`、解码清单与 `tools/expected-manifest.xml` 逐字 `diff`、打印 sha256。

中间产物都在 `build/`（`classes/`、`dex/`、`gen/`、`unsigned.apk`、`key.jks`、`signer/`）。

## 3. 签名

* keystore：`build/key.jks`（首次签名时由 keytool 自动生成）
* alias：`jianhui`
* **storepass：`jianhui123`**
* **keypass：`jianhui123`**
* 算法：RSA 2048，自签，有效期 10950 天（30 年）
* 签名方案：**v1 (JAR) + v2 + v3 全部开启**，`minSdkVersion(24)`
* 证书主体：`CN=JianHui Paint, OU=JianHui, O=JianHui, L=Beijing, ST=Beijing, C=CN`

复现/换签名：

```sh
# 删除后会重新生成（证书指纹会变，已安装的旧 APK 无法覆盖升级）
rm build/key.jks
sh tools/sign.sh build/unsigned.apk build/signed.apk

# 也可以指定自己的 keystore
KEYSTORE=/path/my.jks KEY_ALIAS=mykey STORE_PASS=... KEY_PASS=... \
  sh tools/sign.sh build/unsigned.apk build/signed.apk
```

当前自签证书 SHA-256（首次生成时）：
`1b46b75afdb098978ede58c79dea229943fa743b092069bc7cec1e22560753e7`

注意：apksig 在 `minCheckedPlatformVersion >= 24` 时不会校验 v1（v1 只对 API < 24 有意义），
所以 `tools/Verify.java` 额外用 platform 21 再校验一次 v1，确认 v1 产物真实存在且有效。
要查看真实设备 minSdk 24 下的结果，看 `verified=` 与 `v2=`/`v3=` 即可。

## 4. 各工具说明

### 4.1 清单编码 `tools/axml.js`

```sh
node tools/axml.js tools/manifest.xml build/gen/AndroidManifest.xml
```

* 输入是普通文本 XML（`tools/manifest.xml`），脚本自带极简 XML 解析（元素/属性/注释/声明）。
* 输出 AOSP `ResourceTypes.h` 定义的二进制 XML：
  * 文件头 `RES_XML_TYPE(0x0003)`，headerSize=8。
  * 字符串池 `0x0001`：UTF-16LE、`flags=0`（不排序），headerSize=0x1C；
    **offsets 数组是相对 `stringsStart` 的偏移，首项为 0**。
  * 资源 ID 表 `0x0180`：android 属性名固定排在字符串池最前面 N 项，资源 ID 按索引一一对应。
  * `START_NAMESPACE 0x0100` / `END_NAMESPACE 0x0101` / `START_ELEMENT 0x0102` / `END_ELEMENT 0x0103`。
  * `START_ELEMENT` 布局：chunk 头 8B + lineNumber 8B + comment 12B，然后
    `ns@16, name@20, attributeStart@24(=0x14), attributeSize@26(=0x14), attributeCount@28,
    idIndex@30, classIndex@32, styleIndex@34`，属性从 36 开始（每个 20B：
    `ns, name, rawValue, Res_value{size=8, res0=0, dataType, data}`）。
* 类型：字符串 `0x03`、整数 `0x10`、布尔 `0x12`。`android:screenOrientation`、
  `android:windowSoftInputMode` 这类**枚举属性必须编码成整数**（portrait=1、adjustResize=16），
  否则框架 `getInt()` 会读到默认值。
* 属性 ID **不硬编码**：全部来自 `tools/attr-ids.json`。

### 4.2 属性 ID `tools/gen-attr-ids.sh` + `tools/gen-attr-ids.js`

```sh
sh tools/gen-attr-ids.sh            # 输出 tools/attr-ids.json
```

* 用 `javap -constants` 读 `android.R$attr`（1545 个属性）、`ActivityInfo`（方向枚举）、
  `WindowManager$LayoutParams`（softInput 枚举），生成 JSON。
* `enum` 段是 XML 可取值（lowerCamelCase，如 `adjustResize`），`symbolic` 段是反向映射供解码器展示。
* 修改/升级 android.jar 后删除 attr-ids.json 或直接重跑脚本。

### 4.3 清单解码 `tools/axml-parse.js`（独立实现，用于验证）

```sh
node tools/axml-parse.js build/gen/AndroidManifest.xml           # 打印可读 XML
node tools/axml-parse.js build/gen/AndroidManifest.xml --check   # 校验并打印统计
```

* 与 `axml.js` 完全独立实现（不 import、不共用常量），支持 UTF-16/UTF-8 字符串池。
* 校验：文件头、chunk 边界、字符串池、资源 ID 表与 `attr-ids.json` 的一致性；有异常时 `--check` 退出码 2。
* 修改 `tools/manifest.xml` 后，可用它重新生成期望文本：
  `node tools/axml-parse.js build/gen/AndroidManifest.xml > tools/expected-manifest.xml`
  （`build.sh` 会对默认清单做逐字 `diff`）。

### 4.4 ZIP 打包 `tools/apkpack.js`

```sh
node tools/apkpack.js --out build/unsigned.apk \
  --manifest build/gen/AndroidManifest.xml --dex build/dex/classes.dex \
  [--entry <zip 内路径>=<本地文件> ...]
```

* 手写 ZIP：本地文件头 + 中央目录 + EOCD，deflate（zlib.deflateRawSync）+ 自实现 CRC32。
* 固定 DOS 时间戳（2024-01-01 12:00），相同输入产物字节级一致（可复现构建）。
* 必须在 `AndroidManifest.xml`、`classes.dex` 之外再加资源时用 `--entry`。

### 4.5 签名与验签 `tools/sign.sh` / `Signer.java` / `Verify.java`

```sh
sh tools/sign.sh <in.apk> <out.apk>      # 签名 + 验签（SKIP_VERIFY=1 可跳过验签）
```

* `Signer.java`：加载 JKS/PKCS12，`ApkSigner` 显式开启 v1/v2/v3，`setMinSdkVersion(24)`。
* `Verify.java`：`ApkVerifier` 校验；要求 `verified=true`、`v2=true`、v1 有效（platform 21 复检）、
  至少 1 个签名证书，否则退出码 1。

签名后 `unzip -l` 应能看到：

```
AndroidManifest.xml
classes.dex
META-INF/JIANHUI.SF
META-INF/JIANHUI.RSA
META-INF/MANIFEST.MF
```

## 5. 手工验证命令（实测通过）

```sh
# ZIP 完整性
unzip -t build/hello.apk
unzip -l build/hello.apk

# 清单（两个独立解码器）
node tools/axml-parse.js build/gen/AndroidManifest.xml --check
node verify/axml_decode.js build/gen/AndroidManifest.xml    # captain 的独立解码器

# 期望文本逐字对比
diff -u tools/expected-manifest.xml build/gen/manifest.decoded.xml

# 签名（v1 需在 platform < 24 复检）
java -cp build/signer:/storage/Users/currentUser/.cache/andtools/apksig-8.5.2.jar \
  Verify build/hello.apk 24
```

实测结果（hello-world）：

```
Verify: verified=true
Verify: v1=true (v1 scheme checked at platform 21)
Verify: v2=true
Verify: v3=true
Verify: result=PASS
No errors detected in compressed data of build/hello.apk.
manifest: matches tools/expected-manifest.xml
sha256: c147f4e1bc56289cf8021fe04d2d2e460262af12c143a22aa60d7fc986113e0e
```

## 6. 常见问题

* **`env: exec bash: No such file or directory`**：本机没有 bash，请用 `sh tools/xxx.sh`；
  脚本 shebang 已改为 `#!/bin/sh`。
* **清单字段不对**：先改 `tools/manifest.xml`，再重建并对比 `tools/expected-manifest.xml`。
  如果新增了 `android:` 属性，`axml.js` 会从 `attr-ids.json` 查真实 ID（查不到会直接报错）。
* **javac 报错找不到 android 类**：确认 `android-all-14.jar` 存在且被传给 `-cp`。
* **d8 报 API 相关错误**：`--min-api` 必须不低于清单里的 `minSdkVersion`。
* **安装包解析失败**：优先怀疑 AXML（字符串池 offsets 基准、attrExt 偏移）或 ZIP 结构，
  用 `axml-parse.js --check` 与 `unzip -t` 定位。
* **`build/` 被清理**：`build.sh` 只删 `build/{classes,dex,gen}`，`key.jks`、`hello.apk` 不会丢。
