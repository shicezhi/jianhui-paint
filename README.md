[![build](https://github.com/shicezhi/jianhui-paint/actions/workflows/build.yml/badge.svg)](https://github.com/shicezhi/jianhui-paint/actions/workflows/build.yml)
[![release](https://img.shields.io/github/v/release/shicezhi/jianhui-paint?color=4C6FFF)](https://github.com/shicezhi/jianhui-paint/releases/latest)
[![license](https://img.shields.io/github/license/shicezhi/jianhui-paint)](LICENSE)
[![minSdk](https://img.shields.io/badge/minSdk-24-4C6FFF)](src/com/jianhui/paint)

> 上传前把 `shicezhi` 换成你的 GitHub 用户名：
> `grep -rl shicezhi . | xargs sed -i 's/shicezhi/你的用户名/g'`

# 简绘 · Jianhui Paint

**一个干净、轻量的安卓画板**：光谱调色、5 种笔刷、图层、导出 PNG、作品自动保存、浮动文本框；手机 / 平板都能用，横屏时自动用横构图。

- 📦 直接下载（永远指向最新版）：[https://github.com/shicezhi/jianhui-paint/releases/latest/download/JianhuiPaint.apk](https://github.com/shicezhi/jianhui-paint/releases/latest/download/JianhuiPaint.apk)（约 70 KB，Android 7.0+）
- 🗂 历史版本：[Releases](https://github.com/shicezhi/jianhui-paint/releases)
- 🎬 宣传片：40 秒速览（成品挂在 Releases，源码在 `promo/`，可用脚本重新渲染）
- 🧩 13 个 Java 文件 / 约 5,100 行，**无第三方库、无 XML 布局、无 Jetpack**
- 🔧 不依赖 Android SDK / Gradle / aapt2，APK 由仓库内脚本手工构建，且构建可复现

![封面](docs/cover.png)

## 截图

> 画面来自宣传片的渲染截帧（设计演示，非真机录屏）。

| 主界面 | 调色 |
|---|---|
| ![](docs/screenshots/01-home.png) | ![](docs/screenshots/02-color.png) |

| 图层 | 大屏适配 |
|---|---|
| ![](docs/screenshots/03-layers.png) | ![](docs/screenshots/04-big-screen.png) |

## 功能

| 功能 | 说明 |
| --- | --- |
| 光谱 + RGB 调色 | 饱和度/明度二维面板、360° 色相条、R/G/B 三滑块、`#RRGGBB` 色号输入，四者双向联动，另带最近使用色 |
| 5 种笔刷 | 铅笔（硬边细线）、马克笔（半透明圆头）、喷枪（颗粒散点）、荧光笔（叠加变亮）、橡皮（真·擦除，`PorterDuff.CLEAR`），粗细与不透明度可调 |
| 图层 | 新建 / 删除 / 上移 / 下移 / 向下合并 / 不透明度 / 显隐，最多 12 层，带缩略图 |
| 导出 PNG | 可见图层按各自不透明度合成白底 → PNG；API 29+ 存相册 `Pictures/简绘`，旧系统存应用目录并触发媒体扫描 |
| 作品库 | `files/projects/<id>/`（`project.json` + 每层 PNG + 缩略图），列表带缩略图，启动自动恢复上次作品 |
| 文本框 | 浮动文字可拖动、改字号改色、自动换行，一键合并进图层 |
| 撤销 / 重做 | 原始像素快照，撤销与重做共享 32 MB 预算，下笔路径零压缩（不卡手） |
| 大屏与横构图 | 不锁方向、`resizeableActivity`、`configChanges` 原地重排（撤销历史不丢）、按窗口短边自适应尺寸、对话框限宽；**横屏或大屏新建画布默认横构图（1440×1080）**，可在「更多 → 画布方向」里改成始终竖/横 |

## 亮点：没有 Android SDK 也能构建 APK

这个项目最初是在一台 **HarmonyOS / aarch64、没有 java、没有 Android SDK、没有 Gradle、也没有 aapt2** 的机器上写出来的。所以构建链是手写的：

```
javac ──► d8(r8.jar) ──► classes.dex ─┐
                                      ├─► 自写 ZIP 打包 ─► apksig 签名(v1+v2+v3) ─► APK
AndroidManifest.xml ──► 自写 AXML 编码器 ┤
resources.arsc + 图标 ──► 自写资源表生成 ┘
```

- `tools/axml.js`：按 AOSP `ResourceTypes.h` 手工编码二进制清单；属性资源 ID 用 `javap` 从真实 `android.R$attr` 提取，不硬编码
- `tools/resgen.js`：手写 `resources.arsc`（ResTable → Package → type → entry），让 APK 拥有真正的启动图标
- `tools/mkicon.js`：纯 JS 绘制图标并编码 PNG（自带 CRC32 + zlib），不依赖图像库
- `tools/apkpack.js`：手写 ZIP 打包（含 `resources.arsc` 必须的 STORED + 4 字节对齐）
- `tools/Signer.java` / `Verify.java`：用官方 `apksig` 做 v1+v2+v3 签名与验签

## 构建

需要：**JDK 17**、**Node.js 18+**、`unzip`、POSIX `sh`、`curl`。

```bash
# 1) 拉取构建依赖（android-all / r8 / apksig，约 155 MB）
sh tools/fetch-deps.sh
#    国内网络建议加镜像：
#    MAVEN_MIRROR=https://maven.aliyun.com/repository/central \
#    GOOGLE_MIRROR=https://maven.aliyun.com/repository/google sh tools/fetch-deps.sh

# 2) 出包
sh tools/build.sh --out JianhuiPaint-1.0.apk --dist dist
```

产物：`dist/JianhuiPaint-1.0.apk`（已签名，可直接安装）。构建是**可复现**的：同一份源码 + 同一把 key 得到逐字节相同的 APK。

### 签名

首次构建会在 `build/key.jks` 生成一把 RSA2048 的签名密钥（30 年有效）。
**自己的发布版请换掉它**：删除 `build/key.jks` 重新构建即可。该文件已在 `.gitignore` 中，不会进仓库。

## 验证

不只“能编译”，而是用多套互相独立的实现交叉验证产物：

```bash
sh tools/fetch-deps.sh --verify                 # 校验依赖
sh verify/check.sh dist/JianhuiPaint-1.0.apk    # 一键门禁（7 层）
sh verify/logic/run.sh                          # 纯 JVM 逻辑测试（45 项）
```

`verify/check.sh` 的 7 层检查：

1. **清单**：Google 官方 `binary-resources` 解析器（apkanalyzer 同款）解码 + 15 条断言
2. 自写的、按规范独立实现的 Node 解码器
3. 字节级结构不变量（chunk 必须 4 字节对齐、分块铺满文件）
4. ZIP 对齐（`resources.arsc` STORED + 4 字节对齐，Android 的硬性要求）
5. `resources.arsc` 用官方解析器解析，资源 ID 与文件路径都要能解出来
6. DEX 结构解析（类表）
7. **apktool 的 AOSP 派解析器**严格解析清单

> 第 7 层不是凑数：早期版本里字符串池没有补齐到 4 字节，后续分块整体错位。
> Google 的 Java 版解析器照读不误、全部 PASS，但真机 `PackageParser` 直接报「解析包时出现问题」。
> 现在这条已固化为不变量断言。

`verify/logic/run.sh` 在纯 JVM 上跑核心逻辑（不需要 Android）：色彩 HSV 往返 2000 组随机色、`#RRGGBB` 解析、
JSON 转义与异常输入、笔刷边界钳制、工程文件往返。

## 目录结构

```
├── src/com/jianhui/paint/     业务源码（13 个 .java，UI 全部代码构建）
├── tools/                     构建工具链
│   ├── build.sh               一条命令：javac → d8 → AXML → 图标+资源表 → ZIP → 签名
│   ├── env.sh                 统一解析 JAVA_HOME / ANDTOOLS
│   ├── fetch-deps.sh          下载构建依赖（支持镜像）
│   ├── axml.js / axml-parse.js   二进制清单编码器 / 解码器
│   ├── resgen.js / mkicon.js     资源表与图标生成
│   ├── apkpack.js             手写 ZIP 打包（deflate + CRC32 + 对齐）
│   └── Signer.java / Verify.java apksig 签名 / 验签
├── verify/                    独立验收工具（与 tools/ 实现互不共享假设）
├── promo/                     宣传片：Java2D 逐帧渲染器 + 纯合成配乐脚本
└── dist/                      APK 与安装说明
```

## 已知限制

- **启动图标是传统图标**，没有 Android 8+ 的自适应图标（adaptive-icon）。部分启动器会以「传统图标 + 白底」呈现。
- **作者未在真机上做端到端运行测试**（开发机没有 Android 设备也没有模拟器）。已用编译期 API 24 核查、官方解析器解码、DEX 解析、签名校验与纯 JVM 逻辑测试替代，真机手感建议自行验证。
- 画布只有两档尺寸（竖 1080×1440 / 横 1440×1080），不做任意分辨率；已有作品始终按自身尺寸等比缩放居中。

## 致谢

- **由大肥鱼辅助开发**（代码、构建链、验收工具与宣传片）
- 图标与 UI 视觉均在仓库内以代码 / 脚本生成，无外部素材

## License

[MIT](LICENSE)

---

### English

**Jianhui Paint** — a tiny, clean Android drawing app: spectrum/RGB color picker, 5 brushes, layers, PNG export,
project autosave, floating text, and large-screen support.

No third-party libraries, no XML layouts, no Jetpack. It is built **without the Android SDK, Gradle or aapt2**:
the repository ships its own binary-XML encoder, `resources.arsc` writer, ZIP packer and apksig-based signer.

```bash
sh tools/fetch-deps.sh
sh tools/build.sh --out JianhuiPaint-1.0.apk --dist dist
sh verify/check.sh dist/JianhuiPaint-1.0.apk   # 7-layer cross-checked verification
```

Download the APK from [Releases](https://github.com/shicezhi/jianhui-paint/releases/latest).
Built with assistance from 大肥鱼. MIT licensed.
