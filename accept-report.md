# 简绘 App 独立验收报告

- 验收对象：`dist/JianhuiPaint-1.0.apk`（61,781 B，sha256 `b5c7477072704c4976e68cb9635b647bdd26295ad0e8a6450c1e55d2ec3b245f`）
- 源码：`src/com/jianhui/paint/*.java`（13 文件 / 5,079 行）
- 验收方式：只读通读全部 13 个源文件 + 实际执行 APK 结构/清单/签名/dex/逻辑测试命令；未修改 `src/`、`tools/`。
- 环境限制：宿主为 HarmonyOS aarch64，无 `adb`、无 Android 模拟器（`adb: not found`、`emulator: not found`），因此**无法在真机/模拟器上做运行态点击验证**；「UI 简洁美观」按代码与布局参数静态评估，其余功能按实现路径 + 可执行测试验证。
- 结论：**总评 pass**（逐条需求通过；未发现阻断性缺陷；文末列出不阻断交付的改进建议）。

---

## 一、逐条需求核对

| # | 用户需求 | 实现位置（文件:行） | 判定 | 依据 |
|---|---------|-------------------|------|------|
| 1 | 安卓画图软件 | `src/com/jianhui/paint/MainActivity.java:77`（Activity 入口）、`:158`（顶栏）、`:220`（底部工具栏）；`tools/manifest.xml:8-26`；`PaintCanvasView.java:413-447`（onDraw 绘制图层） | 通过 | 标准 `Activity` + `View` 自绘 + 离屏 `Bitmap` 图层绘制；清单为 LAUNCHER Activity，minSdk 24 / target SDK 34；dex 中 81 个类全部是 `com.jianhui.paint`。 |
| 2 | UI 简洁美观 | `UiKit.java:36-44`（统一色板）、`:70`（圆角背景）、`:214`（统一 Dialog 主题）、`:246`（对话框宽度/布局）；`MainActivity.java:128-155`（FrameLayout 三层布局：顶栏/画布/底部胶囊栏）；`IconButton.java:108-187`（全部图标为 Canvas/Path 自绘，无图片资源） | 通过（静态评估） | 白底 + `#4C6FFF` 主色、圆角卡片、48dp 图标点击区、自绘线性图标，视觉体系一致；无 XML 布局/资源依赖。因无设备，未能实际截图核对渲染效果。 |
| 3 | 可通过光谱或 RGB 色号调色 | `MainActivity.java:803`（颜色弹窗）、`:809`（ColorPickerView）、`:830-874`（RGB 三条滑块 + 联动）、`:844`（#RRGGBB 输入框）；`ColorPickerView.java:97-170`（SV 二维面板 + 色相条绘制）、`:199-269`（触摸选色）；`ColorUtil.java:64-143`（RGB↔HSV）、`:166-190`（十六进制解析） | 通过 | 不是“只有一个 RGB 输入框”：有饱和度/明度二维面板、0–360° 色相光谱条、最近颜色色块、R/G/B 三条 0–255 滑块、十六进制输入，四者双向联动（`MainActivity.java:932-978` 的 `ColorSync`）。 |
| 4 | 可调笔刷种类 | `Brush.java:9-14`（铅笔/马克笔/喷枪/荧光笔/橡皮 5 种）、`:86-116`（名称与说明）、`:118-147`（默认粗细/透明度）；`BrushEngine.java:54-106`（按种类配置 Paint/Xfermode）、`:112-169`（平滑笔迹）、`:171-194`（喷枪散点）；`MainActivity.java:697`（笔刷面板）、`:722-744`（粗细/不透明度滑块） | 通过 | 5 种笔刷有不同绘制算法（贝塞尔平滑、随机散点、半透明叠加、`PorterDuff.Mode.CLEAR` 橡皮），粗细 1–100、不透明度 1–100 可调，选择结果实时回写画布与底栏色块。 |
| 5 | 可以弄图层 | `MainActivity.java:1000`（图层面板）、`:1059-1140`（新建/删除/上移/下移/向下合并）、`:1032-1055`（当前层不透明度）、`:1200-1260`（图层行：缩略图/显隐/选中）；`LayerStack.java:16`（最多 12 层）、`:91`（新增）、`:119`（删除）、`:132/144`（上移/下移）、`:156`（向下合并）、`:181`（清空）、`:193`（合成）；`LayerModel.java:10-93` | 通过 | 图层是真实位图栈：每层独立 `Bitmap`、可见性、不透明度、顺序调整、向下合并且带 alpha 混合；图层结构变化后 `clearHistory()` 避免撤销快照指向错层。 |
| 6 | 可保存画为 PNG | `MainActivity.java:1428`（导出 PNG）、`:1439-1441`（API 29+ / 旧系统分支）、`:1452`（MediaStore 写入相册）、`:1499`（API 24–28 写入应用 Pictures）；`PaintCanvasView.java:316-320` → `LayerStack.java:193-211`（白底合成可见图层）；`ProjectCodec.java:397-413`（工程内图层也按 PNG 持久化） | 通过 | 导出为真正 PNG（`Bitmap.compress(PNG, 100, out)`），白底、包含全部可见图层的透明度；API 29+ 写入 `Pictures/简绘/`，API 24–28 写入应用外部 Pictures 并触发媒体扫描。 |
| 7 | 可直接在界面新建或使用之前画的 | `MainActivity.java:77-91`（启动时恢复最近工程）、`:119-121`（onPause 自动保存）、`:376`（startNewProject）、`:388`（openProject）、`:499`（作品列表）、`:522`（新建空白画布）、`:549-561`（点击列表打开）；`ProjectCodec.java:194`（save）、`:235`（load）、`:289`（list）、`:20-23,163-168`（`filesDir/projects/<id>/{project.json,thumb.png,layerN.png}`） | 通过 | 有真实持久化：保存工程 JSON + 每层 PNG + 缩略图；作品列表按更新时间倒序、带缩略图/时间、可删除；启动自动打开最近作品，列表内可“新建空白画布”。不是空按钮。 |
| 8 | 可插入文本框 | `MainActivity.java:1297`（文本弹窗，新建/编辑两态）、`:1339`（放置到画布）、`:1317`（字号滑块）、`:1357-1395`（更新/合并到图层）、`:1396-1401`（删除文字）、`:286-330`（浮动文字操作栏：编辑/合并/删除）；`PaintCanvasView.java:327`（placeText）、`:359`（commitPendingText）、`:465-480`（拖动文本）；`TextObject.java:92-116`（绘制与包围盒）、`:118-123`（命中测试）、`:126-158`（按画布宽度自动换行） | 通过 | 文本以浮动对象插入，可拖动定位、调字号（12–160）、改内容、改颜色（跟随当前色），最后可“合并到图层”变为像素并随图层保存。实现了“插入文本”的核心语义；没有绘制矩形边框，属于文本对象而非带边框的输入框，但功能满足。 |
| 9 | 最终交付 APK | `dist/JianhuiPaint-1.0.apk`；`dist/安装说明.md` | 通过 | 已签名 APK，v1+v2+v3 全通过，61,781 B；ZIP 完整；清单与预期逐字一致；dex 含 `MainActivity`。 |

---

## 二、常见致命问题检查

| 检查项 | 结论 | 证据 / 说明 |
|--------|------|-------------|
| Activity 启动路径 NPE | 通过 | `onCreate` 先 `setTheme` → `super` → `configureWindow` → `buildUi`（`MainActivity.java:77-91`），再读取工程；`ProjectCodec.list` 对 `root.listFiles()` 为 null 有保护（`ProjectCodec.java:294-298`），`openProject` 全程 `try/catch(Throwable)`（`:388-422`）；默认路径 `startNewProject()` 必定建立图层栈，画布回调对象均在 `buildUi` 之后使用。 |
| Dialog 复用已 attach 的 view | 通过 | 每个弹窗都是 `UiKit.dialog()` + 新建 panel/子 View，`UiKit.showDialog` 只调用一次 `setContentView`（`UiKit.java:246-259`）；`LayersPanel` 的 View 只在其 `show()` 中挂载一次（`MainActivity.java:1021-1157`，`refresh()` 只重建列表行）；无同一 View 挂到两个父容器的路径。 |
| Bitmap 未回收 → OOM | 通过（有压力提示） | 导出位图在 `finally` 中 recycle（`MainActivity.java:1446-1450`）；缩略图 `scaled != source` 才 recycle（`:1288-1291`）；撤销/重做用 `int[]` 原始像素并共享 32MB 预算（`PaintCanvasView.java:24-26,267-285`），不压缩 PNG，交互路径无大对象；打开工程用 `inMutable=true` 解码（`ProjectCodec.java:262-270`），不存在对 immutable bitmap 的 Canvas 写入。极限 12 层时 12×1080×1440×4≈74.6MB + 32MB 历史，低堆设备有压力，见建议 3。 |
| API 24 用了 API 26+ 且无分支 | 通过 | `MainActivity.java:99-110` 用 `Build.VERSION.SDK_INT >= O` 分支处理浅色导航栏；`:1438` 用 `>= Q` 分支处理 MediaStore。用 API 24 的 `android-all-24.jar` 试编译，仅报 6 个“找不到符号”：`VERSION_CODES.O/Q`、`SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR`、`RELATIVE_PATH`、`IS_PENDING` —— 它们全是**编译期内联常量**：dex 字符串里只有字面值 `relative_path`/`is_pending`，没有这些字段名（grep 计数均为 0），故 API 24 设备不会做字段解析。其余 `RippleDrawable`/SeekBar tint/`setElevation` 均为 API 21 级别。 |
| 除零 | 通过 | 画布缩放前检查可用宽高，`viewScale` 有 `<=0 → 0.1f` 兜底（`PaintCanvasView.java:393-404`）；`ColorPickerView` 每次取宽高都判断 `<=0`（`:99-103,245-253`）；`LayerModel.getAlpha255` 除以常量 100；`BrushEngine.spraySegment` 的 `steps` 至少为 1（`:189`）。 |
| 数组越界 | 通过 | `LayerStack.get` 先判 `0<=index<size`（`LayerStack.java:57-62`），`getActiveIndex` 自动修正（`:64-72`）；`applySnapshot` 再校验图层索引（`PaintCanvasView.java:289-307`）；RGB/最近色固定长度 3/6；`ColorSync` 数组长度固定 3。 |
| 画布缩放/平移导致画不上 | 通过 | 绘制侧 `canvas.translate(originX,originY); canvas.scale(viewScale,viewScale)`（`PaintCanvasView.java:428-429`），触摸侧用完全相同的逆变换 `(x-originX)/viewScale`（`:457-458`）；`originX/originY/viewScale` 只由 `updateLayout()` 计算（`:389-412`），且 `onSizeChanged/onDraw` 均调用；`ACTION_DOWN` 用 `pageRect.contains` 限定在页面内（`:462`）。逻辑画布固定 1080×1440，导出与屏幕显示一致。 |

---

## 三、实际执行的验证命令与输出摘录

### 1) `unzip -l` / `unzip -t`

```text
Archive:  dist/JianhuiPaint-1.0.apk
  Length      Date    Time    Name
     1762  01-01-2024 12:00   AndroidManifest.xml
   104612  01-01-2024 12:00   classes.dex
      326  01-01-2024 12:00   META-INF/JIANHUI.SF
     1383  01-01-2024 12:00   META-INF/JIANHUI.RSA
      199  01-01-2024 12:00   META-INF/MANIFEST.MF
  108282                     5 files

No errors detected in compressed data of dist/JianhuiPaint-1.0.apk.
```

### 2) 解析 APK 内二进制清单

任务里写的 `build/AndroidManifest.xml` 实际不存在；构建产物在 `build/gen/AndroidManifest.xml`，且与 APK 内清单字节一致（`cmp` 通过，sha256 均为 `04963f20…`）。用 `unzip -p` 抽出后解析：

```text
$ node tools/axml-parse.js build/gen/AndroidManifest.xml --check
<manifest ... package="com.jianhui.paint" versionCode="1" versionName="1.0">
  <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="34" />
  <application android:label="简绘" android:allowBackup="false" android:hardwareAccelerated="true">
    <activity android:name=".MainActivity" android:exported="true" android:label="简绘"
              android:screenOrientation="portrait" android:windowSoftInputMode="adjustResize">
      <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
      </intent-filter>
    </activity>
  </application>
</manifest>
axml-parse: OK — 7 elements, 15 attrs, 1 ns, 27 strings, 11 res ids
```

另跑 `sh verify/check.sh dist/JianhuiPaint-1.0.apk`：Google `binary-resources` 真值解码 `ground-truth: PASS`、Node 解码一致、结构不变量（chunk/字符串池/资源 ID）全部 `ok`、最终 `RESULT: PASS`。

### 3) apksig `ApkVerifier` 验签

`tools/Verify.java` 直接调用 `com.android.apksig.ApkVerifier`：

```text
Verify: apk=dist/JianhuiPaint-1.0.apk
Verify: minSdk=24
Verify: verified=true
Verify: v1=true (v1 scheme checked at platform 21)
Verify: v2=true
Verify: v3=true
Verify: signerCount=1
Verify: signer=CN=JianHui Paint,OU=JianHui,O=JianHui,L=Beijing,ST=Beijing,C=CN
Verify: result=PASS
```

`keytool -printcert -jarfile` 的证书 SHA-256 与 `dist/安装说明.md` 记录的指纹一致：`1B:46:B7:…:53:E7`。

### 4) `ls -la dist/` 与 sha256

```text
-rw-rw-r-- 1 ... 61781 ... dist/JianhuiPaint-1.0.apk
-rw-rw-r-- 1 ...  2149 ... dist/安装说明.md

b5c7477072704c4976e68cb9635b647bdd26295ad0e8a6450c1e55d2ec3b245f  dist/JianhuiPaint-1.0.apk
```

与安装说明中的 SHA-256 完全一致；`build/sources.txt` 13 个源文件、`build/classes.txt` 81 个类，与 dex 一致；`src/`、`tools/` 中没有比 APK 更新的文件（`find src tools -newer APK` 计数 0）。

### 5) `unzip -p` 抽 classes.dex + grep 关键类

```text
MainActivity       1
PaintCanvasView    1
ColorPickerView    1
Brush              1
BrushEngine        1
LayerStack         1
LayerModel         1
ProjectCodec       1
TextObject         1
UiKit              1

dex: strings=1246 classes=81
app classes (com/jianhui): 81
```

即需求对应的 10 个核心类均在 dex 中，且 dex 内 81 个类全部是 `com.jianhui.paint`（无框架类/第三方类混入）。

### 6) 额外：纯 JVM 逻辑测试（真实执行）

```text
$ sh verify/logic/run.sh
logic tests: 45 passed, 0 failed
RESULT: PASS
```

覆盖 RGB↔HSV 往返（2000 组随机色，最大通道误差 ≤2）、HEX 解析、JSON 工程格式往返/转义/异常输入、笔刷类型与边界钳制。

### 7) 额外：APK 载荷与构建中间产物一致性

```text
manifest: APK内 = build/gen (byte-identical)
dex:      APK内 = build/dex (byte-identical)
```

APK 内 `AndroidManifest.xml` 与 `classes.dex` 的 sha256 分别与 `build/gen/AndroidManifest.xml`、`build/dex/classes.dex` 完全相同，说明交付 APK 确实由当前 `src/` 构建，不存在“产物与源码不一致”。

---

## 四、不阻断交付的观察与改进建议

1. **浮动文字需先“合并到图层”才会进入保存/导出**：`PaintCanvasView.exportBitmap()`（:316-320）与 `ProjectCodec.save` 只处理图层位图，`pendingText` 不参与；用户放置文字后直接点“保存作品/导出 PNG”，浮层文字会丢失。当前 UI 有醒目的“合并到图层”按钮，且放置后有 toast 提示，功能可用；建议在 `saveProject()`/`exportPng()` 前自动提交 pending text，或在保存时弹出提示。
2. **API 24–28 的 PNG 保存位置为应用专属目录**（`MainActivity.java:1499` → `getExternalFilesDir(Pictures)/简绘`），不是公共相册；文件本身是合法 PNG，卸载应用会一并删除。若希望旧系统也出现在系统相册，可申请 `WRITE_EXTERNAL_STORAGE` 并写入公共 Pictures（API 29+ 现有 MediaStore 路径已正确）。
3. **极限内存**：12 层满配 ≈74.6MB 位图 + 32MB 撤销快照，低堆机型（128MB）存在 OOM 风险；建议按 `ActivityManager.getMemoryClass()` 自适应降低层数或历史预算，或在新建第 10 层起提示。默认单层使用无此问题。
4. **无 launcher 图标资源**（清单未声明 `android:icon`）：桌面显示系统默认图标；这是零资源约束下的取舍，不影响安装与功能，但影响“简洁美观”的第一印象。
5. **未做运行态验收**：本环境无 adb/模拟器，无法验证实际点击、软键盘遮挡、不同 DPI 下的视觉和拖拽手感；以上按代码路径与构建产物静态判定。建议在真机上补一次冒烟：启动 → 调色 → 5 种笔刷各画一笔 → 新建/合并/隐藏图层 → 插入文字并合并 → 导出 PNG 到相册 → 杀进程重开确认“之前画的”存在。

---

## 五、总评

**pass**

9 条用户需求均有真实实现（非占位按钮）：光谱色相条 + 饱和度/明度面板 + RGB/HEX 输入、5 种笔刷、完整图层栈、PNG 导出、工程持久化与作品列表、可拖动/可编辑/可合并的文本对象。APK 结构、清单、v1+v2+v3 签名、dex 类集合、载荷可复现性均实测通过；启动路径、Dialog 挂载、API 24 兼容、除零/越界、画布坐标变换等致命项未发现问题。上述 5 条为非阻断改进项，不改变本次验收结论。

---

# 增量复核（t7：修复浮动文本丢失后的重新交付）

- 复核对象：t5 修复后的 `dist/JianhuiPaint-1.0.apk`
  - 大小：61,781 字节（与旧版相同）
  - sha256：`e568f8ed109fa78c9de9564cb8297363973882b0a07ab9c3e1656830b2edda45`（旧版 `b5c74770…`）
  - dex：104,984 字节（旧版 104,612，+372 B），81 个类
- 复核方式：只读源码 + 重跑全部构建/签名/清单/dex/逻辑校验命令；未修改 `src/`、`tools/`。
- 结论：**增量复核通过（pass）**。

## 1. 修复点核对：保存/导出/切换前合并 pendingText

新增方法 `MainActivity.java:455-465`：

```java
private boolean mergePendingTextForPersistence() {
    TextObject pending = canvasView.getPendingText();
    if (pending == null || !pending.hasContent()) {
        return true;                       // 空文本视为无需合并
    }
    if (canvasView.commitPendingText()) {
        return true;                       // 提交成功，文字已画进当前图层
    }
    toast("文字合并失败，请重试");
    return false;                          // 失败中止后续保存/导出/切换
}
```

5 个要求入口全部覆盖（`grep -n mergePendingTextForPersistence`）：

| 入口 | 调用位置 | 行为 |
|------|----------|------|
| 顶部「保存作品」 | `MainActivity.java:193-194` | 合并成功才 `saveProject(true)` |
| 更多 →「保存当前作品」 | `MainActivity.java:664-665` | 合并成功才 `saveProject(true)` |
| 更多 →「导出 PNG 到相册」 | `MainActivity.java:1456-1458`（`exportPng()` 开头） | 合并失败直接 return，不导出 |
| 「新建空白画布」 | `MainActivity.java:541-545` | 合并失败 return；成功先存旧作品再新建 |
| 打开其他作品（作品列表行） | `MainActivity.java:576-580` | 合并失败 return；成功先存当前再打开目标 |

`commitPendingText()`（`PaintCanvasView.java:359-381`）先 `captureUndo()`，再把文字绘制进当前图层并清空 `pendingText`，因此随后 `ProjectCodec.save()`（图层 PNG）和 `exportBitmap()`（图层合成）都会包含文字；原有“合并到图层”按钮路径不受影响。`onPause()` 的自动保存（`MainActivity.java:119-121`）按要求保持“不合并、不打断摆放”，属于明确的设计取舍，不属于回归。

## 2. 回归检查（全部重跑）

| 检查 | 命令 | 结果 |
|------|------|------|
| 签名 | `java -cp build/signer:apksig-8.5.2.jar Verify dist/JianhuiPaint-1.0.apk 24` | `verified=true`，v1/v2/v3 全 true，`result=PASS` |
| ZIP 完整性 | `unzip -t dist/JianhuiPaint-1.0.apk` | `No errors detected` |
| 清单三方校验 | `sh verify/check.sh dist/JianhuiPaint-1.0.apk` | ground-truth PASS、Node 解码一致、结构不变量 PASS、`RESULT: PASS` |
| 清单 diff | `node tools/axml-parse.js build/gen/AndroidManifest.xml --check` + `diff -u tools/expected-manifest.xml` | 无差异，逐字一致 |
| 逻辑测试 | `sh verify/logic/run.sh` | `logic tests: 45 passed, 0 failed`，`RESULT: PASS` |
| dex 类数 | `node verify/dex_classes.js`（从 APK 抽取） | `classes=81`，81 个均为 `com.jianhui.paint` |
| 类名回归 | 对比修复前/后 dex 的 81 个类名清单 | 完全一致，无新增/丢失类 |
| 方法存在性 | `strings classes.dex \| grep mergePendingTextForPersistence` | 命中（含 d8 生成的 `-$$Nest$m…` 访问桥） |
| 载荷一致性 | `cmp` APK 内 manifest/dex 与 `build/gen`、`build/dex` | 均字节一致 |
| 清单不变 | `cmp` 新旧 APK 内 manifest | 字节一致（sha256 `04963f20…`），差异仅在 dex 与签名文件 |

说明：修复前 dex 的 sha256 为 `5e3a2b76…`（104,612 B），新 dex 为 `2d58bb67…`（104,984 B），差异符合“仅新增一个私有方法及其访问桥”的预期；旧 APK 的 manifest 与新 APK 完全相同。

## 3. 安装说明一致性

`dist/安装说明.md` 已同步且与实际 APK 一致：

- 文件大小 `61,781 字节` ✓（`ls -l` 实测 61,781）
- SHA-256 `e568f8ed109fa78c9de9564cb8297363973882b0a07ab9c3e1656830b2edda45` ✓（`sha256sum` 实测相同）
- 证书 SHA-256 指纹 `1B:46:…:53:E7` ✓（`keytool -printcert -jarfile` 实测一致）
- 文档中不再出现旧哈希 `b5c74770…` 或旧 dex 大小 104,612 ✓

## 4. 增量复核结论

**增量复核通过。**

t5 的修复在源码与 dex 中均真实存在，5 个保存/导出/切换入口全部接入，合并失败会中止并提示，不会产生“画面上有字、保存却没有”的静默丢失；签名、清单、dex 类集合、ZIP 完整性与逻辑测试全部通过，未引入回归；安装说明的大小与 SHA-256 已与当前交付物一致。原报告“四、建议 1”已由本次修复解决；其余 4 条非阻断建议（API 24–28 PNG 目录、极限内存、launcher 图标、无运行态验证）保持不变，仍不阻断交付。

---

## 六、Captain 追加：启动图标（验收后补做）

验收时的交付物没有启动图标（清单未声明 `android:icon`）。本机无 aapt2，图标链路是手写的，补做内容与验证如下。

### 新增产物与实现

| 项目 | 实现 |
| --- | --- |
| 图标绘制 | `tools/mkicon.js`：纯 JS 4x 超采样绘制（圆角方块 + 靛蓝→紫渐变 + 白色笔锋弧线 + 琥珀色圆点），自带 PNG 编码器（zlib + CRC32），无任何图像库 |
| 资源表 | `tools/resgen.js`：手写 `resources.arsc`（ResTable → Package 0x7f → type `mipmap` → entry `ic_launcher`，默认配置），资源 ID `0x7f010000` |
| 清单引用 | `tools/manifest.xml` 增加 `android:icon="@0x7f010000"`；`tools/axml.js` 新增 `TYPE_REFERENCE` 编码 |
| ZIP 对齐 | `tools/apkpack.js` 支持 STORED + 4 字节对齐；`resources.arsc` 必须未压缩且对齐（targetSdk 30+ 的硬性要求） |
| 构建 | `tools/build.sh` 自动生成图标与资源表并打包 |

### 实测验证

```
Google 官方解析器解析清单:   application icon=0x7f010000/REFERENCE        PASS
Google 官方解析器解析 arsc:  entry 0x7f010000 key=ic_launcher STRING
                            -> res/mipmap/ic_launcher.png                PASS
ZIP 对齐:                    resources.arsc stored, data offset 53408 (4-byte aligned) PASS
图标 PNG:                    APK 内 res/mipmap/ic_launcher.png 192x192，与生成物 sha256 一致 PASS
签名:                        verified=true, v1/v2/v3=true, result=PASS
verify/check.sh:             RESULT: PASS（清单 15 项断言 / 结构不变量 / 对齐 / 资源表 / DEX / 图标）
```

新交付物：`dist/JianhuiPaint-1.0.apk`，66,009 字节，
sha256 `4e86f7b436df2016a3b0bd504aa61989f3e11b76d22ba11ff0d9dfb0aa50109e`。
源码（`src/`）与上一版完全一致，`classes.dex` 未变，仅新增资源表、图标与清单属性。

### 已知差距

启动图标是**传统图标**而非 Android 8+ 的 adaptive-icon（自适应图标）。后者还需手写编译
`<adaptive-icon>` 的 binary XML 与多配置资源表；本机无真机可验证 drawable 是否被正确 inflate，
为免出现"图标在 API 26+ 上完全不显示"，本次未启用，保留为可选后续项。

---

## 七、Captain 追加：真机装不上的根因与修复（重要）

用户在 Android 手机上安装时报 **「解析包时出现问题。」**，即 `PackageParser` 解析失败。定位过程与结论：

### 根因：AXML 字符串池没有补齐到 4 字节

`tools/axml.js` 的 `encodeStringPool()` 直接把「头部 + 偏移数组 + 字符串数据」拼接输出，
没有把 chunk 长度补成 4 的倍数。只要字符串数据总长不是 4 的倍数，**字符串池之后的所有分块整体错位**
（资源 ID 表、命名空间、元素…），真机 `ResXMLTree` 读到错位处就报错退出。

实测数据（同一份编码器）：

```
b1.xml (manifest + versionCode + <uses-sdk minSdkVersion>)  poolSize=298  size%4=2  -> 解析失败
b3.xml (manifest + versionCode + <uses-sdk targetSdkVersion>) poolSize=304  size%4=0  -> 解析正常
交付清单                                                      poolSize=950  size%4=2  -> 解析失败
```

修复后 `poolSize=952`，所有分块 4 字节对齐，`PackageParser` 可正常解析。

### 为什么之前的验证没抓到

`binary-resources`（Google 的 Java 版解析器）与我自己写的解码器都是**按 size 顺序遍历**、
不做对齐校验，所以能在错位数据上"照读不误"，全部报 PASS。这类缺陷只有严格实现能抓。
新增的验证层：用 **apktool 的 AOSP 派解析器**（`verify/AxmlStrict.java`）完整走一遍清单；
它在修复前直接报 `AXML hit unexpected end of file at byte: 0x70A` / `Unknown chunk type`，修复后
完整解析出全部 15 个事件。另新增 `verify/chunks_aligned.js` 与 `axml_invariants.js` 的
「每个 chunk 必须 4 字节对齐」断言。

### 复验结果（修复后）

```
verify/check.sh dist/JianhuiPaint-1.0.apk   RESULT: PASS
  清单 15 项断言（含 icon=0x7f010000/REFERENCE）        PASS
  每个 chunk 4 字节对齐 / 分块铺满文件                   PASS
  resources.arsc: Google 真值解析 + 7 个 chunk 对齐检查  PASS
  ZIP: resources.arsc STORED + 4 字节对齐                PASS
  图标 PNG 192x192                                       PASS
  apktool 完整解码 APK：零告警，icon 解出 @mipmap/ic_launcher，sdkInfo 24/34  PASS
apksig: verified=true, v1/v2/v3=true, result=PASS
```

新交付物：`dist/JianhuiPaint-1.0.apk`，66,009 字节，
sha256 `8e256fe5bca9e2024ab2634868375add7c0298d440c906a672f55d7540d7c59e`。
与失败版本相比只差 2 个字节（清单字符串池补齐 + 清单长度 1802→1804），`classes.dex` 未变。

---

## 八、Captain 追加：大屏适配（电脑 / 平板）

### 改动

| 文件 | 改动 |
| --- | --- |
| `tools/manifest.xml` | 去掉 `android:screenOrientation="portrait"`（不锁竖屏）；`application` 加 `android:resizeableActivity="true"`；`activity` 加 `android:configChanges="4000"` |
| `MainActivity.java` | `buildUi()` 拆成 `buildRoot()` + `installChrome()`；新增 `onConfigurationChanged()`，尺寸变化时只重排顶栏/底栏/浮动文本栏，**画布 View 实例不变**（撤销历史、正在编辑的浮动文字都不丢），也不会因拖窗口反复 `onPause` 落盘 |
| `MainActivity.installChrome()` | 按 `UiKit.uiScale()` 统一缩放顶栏高度、底部胶囊高度、图标尺寸、圆角、字号、边距；画布 padding 由同一套度量推导并随窗口刷新；大屏顶栏宽度取 `min(窗口宽, 900dp)` 并居中 |
| `UiKit.java` | 新增 `windowSmallestDp / isLarge(≥600dp) / isExtraLarge(≥840dp) / uiScale(1.0,1.12,1.22) / isShortWindow(<520dp) / maxDialogWidthPx(520,600,680dp)`；面板内边距与次按钮尺寸随之缩放；`showDialog` 改用 `maxDialogWidthPx` |
| `ColorPickerView.java` | 饱和度/明度面板高度封顶 320dp，避免大屏对话框变宽后色板变成巨块 |

`configChanges=4000` 位掩码含义：keyboardHidden 0x020 + orientation 0x080 + screenLayout 0x100 + uiMode 0x200 + screenSize 0x400 + smallestScreenSize 0x800。apktool 已把它还原成
`keyboardHidden|orientation|screenLayout|screenSize|smallestScreenSize|uiMode`，与意图一致。

### 复验

```
verify/check.sh  RESULT: PASS
  清单断言：resizeableActivity=true、configChanges=4000、screenOrientation 已移除   PASS
  apktool 严格解析 / Google 真值解析 / chunk 对齐 / ZIP 对齐 / 资源表 / 图标        PASS
apksig: verified=true, v1/v2/v3=true, result=PASS
verify/logic/run.sh: 45 passed / 0 failed
```

新交付物：`dist/JianhuiPaint-1.0.apk`，66,009 字节，
sha256 `5ae6d35551ce1bd629552d4ba93a0dbe5b941a1eaaa8304005648190e16db684`。

### 仍未验证的部分

本机无 Android 设备/模拟器，**"大屏上的实际观感"没有真机验证**：不同 DPI、平板分屏、自由窗口拖拽时的重排效果只能靠代码路径与度量推导保证。建议在平板上试：转屏 → 拖窗口大小 → 分屏 → 检查撤销是否还在、工具栏是否被遮挡。


---

## 九、Captain 追加：用户反馈的三个问题与修复

### 1) 笔刷弹窗里调不了粗细（真 bug）

两处叠加：

* `UiKit.showDialog()` 用 `WRAP_CONTENT` 给窗口高度，而内容又是 `ScrollView`。
  「笔刷」面板有 5 组笔刷行 + 2 条滑块 + 按钮，总高度超过屏幕，窗口不会被限制高度，
  **底部的「粗细 / 不透明度」滑块被挤出屏幕且无法滚动到** → 表现为调不了粗细。
  修复：`showDialog` 显示后在 `post()` 里测量，超过屏幕 86% 就把窗口高度封顶，`ScrollView` 随即可以滚动。
* `Brush.setType()` 每次都把 `size/alpha` 重置成该笔刷的默认值，
  所以"调好粗细 → 换个笔刷"就白调了，也容易被当成调不了。
  修复：`setType()` 只切种类，保留用户调好的粗细与不透明度（构造时仍用默认值）。

### 2) 横屏 / 大屏默认横构图

* `PaintCanvasView` 的画布尺寸从静态常量改为实例字段，由 `LayerStack` 的宽高决定。
* `MainActivity.decideCanvasSize()`：用户设置优先；否则**横屏窗口或大屏默认横构图（1440×1080）**，其余竖构图（1080×1440）。
* 新增设置：「更多 → 画布方向」= 跟随屏幕（默认）/ 始终竖构图 / 始终横构图，写入 `SharedPreferences`。
  设置只影响**之后新建**的画布，已有作品保持原尺寸（不破坏用户的作品）。
* `TextObject` 的自动换行宽度改为跟随画布宽度。

### 3) 宣传片不再声称支持电脑

`promo/PromoRenderer.java` 的"大屏"镜头改为三格：手机竖屏·竖构图 / 平板横屏·横构图 / 手机横屏·横构图，
标题改为「手机 · 平板 都能用」，副标题强调「横屏或大屏会自动用横构图」。README、安装说明、B 站文案同步去掉"电脑"。

### 复验

```
tools/build.sh：85 个类 → dist/JianhuiPaint-1.0.apk（70,105 字节）
apksig：verified=true / v1 / v2 / v3 = true / result=PASS
verify/check.sh：7 层全部 PASS
verify/logic/run.sh：45 passed / 0 failed
```
