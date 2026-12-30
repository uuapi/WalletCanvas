<div align="center">

# WalletCanvas · Google Wallet 卡面自定义

**替换 Google Wallet 支付卡卡面 · 自动探测卡面入口 · 单一替换决策点 · 四文件跨进程桥 · ApkUiKit COUI 四页签**

[![CI](https://github.com/uuapi/WalletCanvas/actions/workflows/android.yml/badge.svg)](https://github.com/uuapi/WalletCanvas/actions/workflows/android.yml)
[![Release](https://img.shields.io/github/v/release/uuapi/WalletCanvas?color=4338CA&label=release)](https://github.com/uuapi/WalletCanvas/releases)
[![Platform](https://img.shields.io/badge/platform-Android%2012%2B-3DDC84?logo=android&logoColor=white)](#系统要求)
[![LSPosed](https://img.shields.io/badge/LSPosed-libxposed%20API%20102-4338CA?logo=x)](#构建)
[![UI](https://img.shields.io/badge/UI-ApkUiKit%200.12.1%20%2B%20Compose-7F52FF?logo=jetpackcompose&logoColor=white)](#界面)
[![minSdk](https://img.shields.io/badge/minSdk-31-blue)](app/build.gradle)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE)

*效果级并集融合 [gwallet-cardart](https://github.com/andyching168/gwallet-cardart) 与 [ZetaCard](https://github.com/hxfuxyy/ZetaCard) · 包名 `io.github.uuapi.walletcanvas` · 独立签名维护*

</div>

---

## 目录

- [三分钟上手](#三分钟上手)
- [这是什么](#这是什么)
- [问题背景：Google Wallet 卡面怎么换](#问题背景google-wallet-卡面怎么换)
- [工作原理](#工作原理)
  - [替换决策](#替换决策)
  - [Hook 位点矩阵](#hook-位点矩阵)
  - [图像合成管线](#图像合成管线)
  - [四文件跨进程桥](#四文件跨进程桥)
- [界面](#界面)
- [可选功能](#可选功能)
  - [隐私素卡](#隐私素卡)
  - [批量套用与还原](#批量套用与还原)
  - [新卡自动换肤](#新卡自动换肤)
  - [设计编辑器：照片、参数、预览、双槽位与配方](#设计编辑器照片参数预览双槽位与配方)
  - [模板库与自定义双色渐变](#模板库与自定义双色渐变)
  - [在线卡面素材库（Cardentify / CardArt）](#在线卡面素材库cardentify--cardart)
  - [图层样式、贴纸、照片编辑与局部打码](#图层样式贴纸照片编辑与局部打码)
  - [深色自动换肤与定时 / 每日轮换](#深色自动换肤与定时--每日轮换)
  - [充电 / 低电量场景规则](#充电--低电量场景规则)
  - [单卡隐藏与每卡多设计轮换](#单卡隐藏与每卡多设计轮换)
  - [卡类型识别与推荐模板](#卡类型识别与推荐模板)
  - [相似卡防混淆](#相似卡防混淆)
  - [多图层与照片主色叠加](#多图层与照片主色叠加)
  - [原卡保留换肤](#原卡保留换肤)
  - [自动探测卡面入口](#自动探测卡面入口)
  - [位点兜底与内部诊断（进阶）](#位点兜底与内部诊断进阶)
  - [快捷设置磁贴与自愈巡检](#快捷设置磁贴与自愈巡检)
  - [版本历史、标签与批量套用](#版本历史标签与批量套用)
  - [设计管理页与设计包](#设计管理页与设计包)
  - [替换趋势折线图](#替换趋势折线图)
  - [隐私与安全：应用锁、防截屏、隐私素卡颜色](#隐私与安全应用锁防截屏隐私素卡颜色)
  - [首次引导与一键修复](#首次引导与一键修复)
  - [快捷方式、小组件与深链配方](#快捷方式小组件与深链配方)
  - [文件级备份与 OneShot 界面](#文件级备份与-oneshot-界面)
  - [配置快照](#配置快照)
- [兼容性与降级设计](#兼容性与降级设计)
- [工程与质量](#工程与质量)
- [构建](#构建)
- [发布到 LSPosed 仓库](#发布到-lsposed-仓库)
- [卸载与还原](#卸载与还原)
- [安装](#安装)
- [排障](#排障)
- [与参考项目对比](#与参考项目对比)
- [路线图](#路线图)
- [参考引用](#参考引用)
- [致谢与许可](#致谢与许可)

---

## 三分钟上手

| 步骤 | 操作 | 完成标志 |
|---|---|---|
| 1 | LSPosed 中启用模块，作用域只勾选 **Google Wallet**，重启 Google Wallet | 「状态」页结论卡从「尚未收到模块状态」变为「正在准备卡面入口 / 卡面替换生效中」 |
| 2 | 打开一次 Google Wallet 并浏览卡片，模块会按当前安装包自动适配卡面入口，无需填写任何类名 | 指标瓦片「卡面入口」显示 **已就绪**，检查项「卡面入口」显示 **通过** |
| 3 | 打开一次 Google Wallet 并浏览卡片列表 | 「卡片」页出现已识别卡面 URL 条目 |
| 4 | 「卡片」页选择目标卡片 →「选择卡面」→ 选一套内置设计 | 卡片状态变为 **已换肤**，Wallet 重启后卡面生效 |

之后「状态」页的结论卡会直接用「正在准备 / 已就绪 / 待处理」等状态说明当前进展，界面不展示类名、方法名、位点列表或位点数等内部细节。

> 需要 **Root + LSPosed（libxposed API 102）**。模块不在代码中固化混淆类名：默认开启 **自动探测卡面入口**，首次打开 Google Wallet 时由模块解析安装包里的 `classes*.dex`，按结构找到图片请求构建器并自动挂载；Wallet 升级导致类名变化时会自动重新扫描，无需重装模块。界面不再提供位点编辑；确需兜底时直接编辑 `config.json` 的 `hookSignatures`（见[位点兜底与内部诊断（进阶）](#位点兜底与内部诊断进阶)与 [M0 探针指南](docs/M0-探针指南.md)）。

---

## 这是什么

围绕 Google Wallet 卡面替换，社区已有两条实现路线：`gwallet-cardart` 走 **Glide 磁盘缓存覆写**（常驻监听 + 写 journal），`ZetaCard` 走 **LSPosed 渲染层 Hook**。WalletCanvas 不再叠加第三套机制，而是把两者**最终呈现给用户的效果**取并集，再在实现层去重：

| 增量 | 内容 |
|---|---|
| **统一替换决策** | 全项目唯一 `ArtworkResponder.resolve(artUrl, context)`：读 `config.json`、记录 `seen.json`、返回本地 `file://` URI 或 `null` 原样放行。URL 入口 Hook 直接改图片加载入参，渲染链路无需改动 |
| **统一写入口** | 全项目唯一 `ArtworkCoordinator`：编译设计 → 发布 `artworks/<hash>.png` → 更新映射 → 重启 Wallet。Hook 进程只做哈希查找，不参与合成 |
| **统一图像管线** | 全项目唯一 `ArtworkComposer`：以 `DesignSpec` 为输入做纯函数重合成，底图每次从源重新加载，重复编辑不叠加旧图层 |
| **不重复造轮子** | 不常驻覆写 Glide 缓存、不使用 `inotifyd`、不合成 journal、不维护第二套 WebUI；仅保留 `OneShotExporter` 作为临时 root 兼容出口 |
| **界面** | Jetpack Compose + ApkUiKit 0.12.1，四页签「状态 / 卡片 / 时间线 / 设置」，默认 COUI 皮肤，可切换四套设计语言 |
| **可适配** | Hook 位点由 `config.json` 的 `hookSignatures` 驱动，按当前 Wallet 版本配置，不在代码中固化混淆名 |

本工程采用独立签名 `CN=uuapi Personal Android Signing`；因链接 GPL-3.0 的 ApkUiKit，整体以 **GPL-3.0** 分发。

---

## 问题背景：Google Wallet 卡面怎么换

Google Wallet 的支付卡卡面由远端图片 URL 下发，应用在运行时通过图片加载库拉取、缓存并渲染：

```mermaid
flowchart LR
    DATA[卡片数据] --> URL["卡面 URL<br/>https://…/art.png"]
    URL --> LOADER[图片加载库<br/>磁盘缓存 + 解码]
    LOADER --> RENDER[卡面渲染]
    RENDER --> SCREEN[列表 / 刷卡界面]
```

想替换最终显示，只有三个可介入的位置，各自代价不同：

| 介入位置 | 代表实现 | 做法 | 局限 |
|---|---|---|---|
| 磁盘缓存文件 | `gwallet-cardart` | 覆写 `cache/image_manager_disk_cache/<sha256(url)>.0`，必要时构造缓存项并补写 Glide journal | 依赖固定缓存路径与 Glide 内部格式，常驻监听（`inotifyd`）复杂，无法区分卡片语义 |
| 渲染层 | `ZetaCard` | Hook 渲染节点替换位图 | 依赖渲染框架实现，版本更新与混淆变化影响面大 |
| **图片加载入口（本模块）** | WalletCanvas | Hook 接收卡面 URL 的方法，把 `https://…` 替换为 `file://…/artworks/<hash>.png` | 需要定位当前 Wallet 版本的入口位点（本模块自动探测，手动位点兜底） |

入口替换的好处是：替换后的图片仍由 Wallet 自己的图片加载库缓存与解码，缓存键、圆角裁切与渲染流程全部沿用原生逻辑；模块只需要维护「URL → 本地文件」这一张映射。

---

## 工作原理

`XposedMain`（libxposed API 102 入口）在 `onPackageReady` 中校验包名 `com.google.android.apps.walletnfcrel`，随后调用 `WalletArtHook.install()` 异步安装 Hook。

```mermaid
flowchart TB
    subgraph APP["WalletCanvas App 进程（RootFs）"]
        UI["四页签 UI"] --> COORD["ArtworkCoordinator<br/>唯一写入口"]
        COORD --> COMPOSER["ArtworkComposer<br/>Lanczos3 + 模板渲染"]
        COORD --> ROOT["RootShell<br/>su 写文件 / 重启 Wallet"]
    end
    subgraph WALLET["Google Wallet 进程（LocalFs）"]
        XM["XposedMain"] --> HOOK["WalletArtHook<br/>自动探测 + 手动位点"]
        PROBE["AutoHookSites.probe()<br/>classes*.dex 结构筛选"] --> HOOK
        HOOK --> RESP["ArtworkResponder.resolve()<br/>唯一决策点"]
        RESP --> LOADER["图片加载库"]
    end
    ROOT -- "config.json" --> HOOK
    ROOT -- "artworks/hash.png" --> RESP
    RESP -- "seen.json（追加）" --> UI
    HOOK -- "auto-hooks.json 缓存" --> PROBE
    HOOK -- "status.json（含 autoSites）" --> UI
```

### 替换决策

所有位点共享同一个决策函数，规则固定且可预测：

```mermaid
flowchart TB
    A["resolve(artUrl, context)"] --> B{"以 http 开头?"}
    B -- 否 --> X["返回 null · 原样放行"]
    B -- 是 --> C["计算 sha256 · 追加 seen.json"]
    C --> D{"globalMode 为 privacy / demo?"}
    D -- 是 --> E["返回 artworks/__mode.png"]
    D -- 否 --> F{"cards 存在该 sha256 且 enabled?"}
    F -- 否 --> X
    F -- 是 --> G{"context 为 tap / quickdraw?"}
    G -- 是 --> H["tapDesignId ?: listDesignId"]
    G -- 否 --> I["listDesignId"]
    H --> J{"designs 存在且图片文件存在?"}
    I --> J
    J -- 否 --> X
    J -- 是 --> K["返回 file://…/artworks/sha256(designId:updatedAt).png"]
```

- **输出文件名由 `designId` 与 `updatedAt` 决定**：App 侧合成与 Hook 侧查找用同一公式，Hook 进程不需要读取设计参数或位图；
- **规范化 URL 作为卡身份**：先以 `canonicalize(artUrl)`（仅保留 `w` / `h` / `s` / `sz` / `size` 等尺寸参数，丢弃 token / 签名）的 sha256 查 `cards`，未命中再回退原始 URL 的 sha256 以兼容旧映射——签名 token 轮换不再导致同一张卡被识别成新卡；
- **热路径缓存**：`resolve()` 按 `config.json` 的修改时间与大小缓存配置快照，仅在文件变化时重读；URL → 卡身份摘要（规范化与原始两种键）按 256 条 LRU 缓存，一次加载经过多个 setter 时不重复做规范化与 SHA-256；`artworks/*.png` 的 PNG 校验结果按文件 stamp 缓存，命中时不再重复读文件头；同一 URL 的重复观察按 10 分钟冷却合并写入 `seen.json`，写入由单独的守护线程异步入队（不阻塞决策路径），文件超过 600 行时压缩为最近 300 条；
- **上下文**：`contextOf()` 优先使用位点自带的 `context` 字段；留空时按声明类名关键字判定——含 `quick` / `tap` 记为 `tap`，含 `cache` 记为 `cache`，其余为 `list`；`tap` 上下文优先使用 `tapDesignId`，未配置时回退 `listDesignId`；
- **全局模式优先于单卡映射**：隐私素卡在查 `cards` 之前生效，因此已识别和未识别的卡片都会被统一覆盖；
- **新卡自动套肤**：未命中映射且 `autoSkinNewCards` 开启时，只有用户配置的位点（非 `auto` 且非 `observe` 上下文）回退到内置 `builtin_*` 设计（默认 `gradient`），不依赖 App 常驻；
- **自动位点只处理受跟踪的地址**：`auto` / `observe` 上下文下，只有已在本机映射过的地址，或来自存放卡面的 Google 图片 CDN（`googleusercontent.com` / `ggpht.com`）的地址才算受跟踪；只有受跟踪的地址会被记录为已识别、被全局隐私 / 演示模式与场景规则替换，其他主机上的图标、插画以及仅仅扩展名像图片的地址一律原样放行；手动配置的位点对交到手里的地址保持原有行为；
- **配置读不到时宁可不做**：Hook 侧读取配置时，文件存在但读不到或解析失败不会退回空配置，而是继续沿用上一份可用快照并在下次调用重试；
- **任何一步不满足都返回 `null`**，调用原方法，系统保持原行为。

### Hook 位点矩阵

`WalletArtHook` 读取 `config.json` 中启用的 `hookSignatures`，并在 `autoImageLoaderHook` 开启时自动探测当前 Wallet 安装包的图片请求构建器；两类位点都按「完整类名 + 方法名 + 参数类型（可留空）」在 Wallet 的 `ClassLoader` 中查找方法并安装拦截：

| 位点类型 | `replaceMode` | 匹配条件 | 拦截行为 |
|---|---|---|---|
| **URL 参数入口（推荐）** | `arg` | 类名 + 方法名 + 参数类型完全一致；参数类型留空表示不限定 | 取 `urlArgIndex` 指向的实参，若为 `http` 字符串则交给 `resolve()`；命中时替换该实参后调用原方法；未命中直接调用原方法，不再扫描其他参数 |
| **URL 返回值入口** | `result` | 同上 | 先执行原方法，返回值是 `http` 字符串时交给 `resolve()` 替换 |
| **参数兜底扫描** | `arg` | 同上 | `urlArgIndex` 位置不是 URL 时，扫描其余 `String` 参数，对首个可替换的 URL 做替换 |
| **自动探测位点（默认开启）** | `arg` | 开启 `autoImageLoaderHook` 后，先试内置 Glide / Coil 候选；再扫描 Wallet 进程加载的 APK 内 `classes*.dex`，按结构筛选图片请求构建器（见[自动探测卡面入口](#自动探测卡面入口)） | 对探测到的类，所有 `(Object) → 自身` 与 `(String) → 自身` 方法都装 `arg` 位点（Object 在前）；命中已映射卡片时替换为本地 `file://`，以 `auto` 上下文记录；与手动位点重复的签名自动跳过 |
| **自动观察位点** | `observe` | `android.net.Uri#parse(String)` | 只把 URL 记入 `seen.json`，不改参数 |

- 参数类型适配：`String` 直接替换；非 `String`（如 `GlideUrl` 一类模型）尝试调用其单 `String` 构造器构造新实例；**无法安全适配时返回原参数放行**，不会把 String 塞进对象参数导致 `ClassCastException`；
- 找不到类或方法时跳过该位点，不抛异常、不阻塞安装，其余位点继续；
- 安装结果汇总写入 `status.json`：`active`（至少 1 个位点生效）、`failed`（0 个）、`loading`（安装中）；`message` 形如「已挂载 N 个卡面入口（配置 a · 自动 b，X ms）」，部分位点安装失败会附加失败原因。

### 图像合成管线

`ArtworkComposer.compose(spec, original, badgeOverlay, badgeRegion, accentSeed, targetWidth, namePainter)` 是预览与输出共用的唯一合成函数（`targetWidth` 供缩略图按目标宽度直接合成，无需先出全尺寸图再缩小）：

| 阶段 | 实现 |
|---|---|
| 底图 | 有 `sourcePath` 时解码本地图片并用 `Lanczos3Resampler`（3-lobe）缩放到目标尺寸；否则由 `DesignCatalog` 按模板程序化绘制 |
| 色调 | `brightness`（0.2–2.0）与 `shade`（0–0.75）通过 `ColorMatrixColorFilter` 应用 |
| 图层 | 按 `LayerSpec` 的 `x / y / scale / alpha / visible` 绘制（当前为占位圆角块，真实素材图层在 M1 接入） |
| 徽标与卡名 | `preserveOriginalBadge` 且有 `badgeOverlay` 时叠回原徽标（`badgeRegion` 存在时按框选矩形原位叠回，否则沿顶部通栏铺满卡面宽度）；`showCardName` 时先在底部叠一层渐隐暗角保证白字可读，再由 `namePainter` 绘制卡名；`accentFromCard` 时的色标为渐变胶囊并带高光点 |
| 遮罩 | 传入 `original` 时以 `DST_IN` 应用原卡 alpha mask，保留圆角与透明区（合成器已支持，App 编译路径在 M1 传入原卡位图） |
| 输出 | 默认 `1032 × 812`；传入原图时为原图 2× 尺寸；PNG 无损写入 `artworks/` |

内置设计 10 套：`gradient`、`stripe`、`dots`、`grid`、`wave`、`diagonal`、`mesh`、`carbon`、`noise`、`prism`，由 `DesignCatalog` 程序化渲染，不依赖外部素材（已移除原 Zeta 风格的 6 套内置渐变）。每套模板最后都会经过同一道 `finish` 光照收尾（左上柔光、斜向光泽、边缘暗角，自定义双色渐变同样适用）；所有随机量使用固定种子，程序化渲染保持确定性，Wallet 侧与 App 内预览输出一致。

### 四文件跨进程桥

App 与 Wallet 之间不通过 Binder 或广播通信，只通过 Wallet 私有目录下的四个文件交换状态：

```text
/data/data/com.google.android.apps.walletnfcrel/files/walletcanvas/
├── config.json          # 全局模式、卡片映射、设计定义、Hook 位点
├── seen.json            # Hook 捕获的卡面 URL（JSON Lines，追加写）
├── status.json          # 注入状态、已挂载位点数、失败原因
├── auto-hooks.json      # 自动探测结果缓存（Hook 写、Hook 读，App 经 status.json 展示）
└── artworks/<hash>.png  # 合成后的卡面图片
```

| 文件 | 写入方 | 读取方 | 格式 | 用途 |
|---|---|---|---|---|
| `config.json` | App（`RootFs`） | Hook（`LocalFs`） | JSON | `globalMode`、`cards`（`listDesignId` / `tapDesignId` / `enabled` / `revision`）、`designs`、`hookSignatures`、`autoSkinNewCards`、`autoImageLoaderHook`，以及预留的 `rules` |
| `seen.json` | Hook（`LocalFs`） | App（`RootFs`） | 每行一条 JSON | `url`、`sha256`（规范化 URL 摘要）、`context`、`seenAt`；重复观察按 10 分钟冷却合并，超过 600 行压缩为最近 300 条；App 读取最近 300 条并按 `sha256` 去重 |
| `status.json` | Hook | App | JSON | `state`（`idle` / `loading` / `active` / `failed`）、`walletVersion`、`hookSites`、`replaceSites`、`lastUpdate`、`message`，节流写入的 `resolveCount` / `hitCount` / `lastResolve`，本次挂载的结构探测位点 `autoSites`，以及内置 Glide / Coil 自动位点调用栈产生的 `suggestedSites` |
| `auto-hooks.json` | Hook（`LocalFs`） | Hook（`LocalFs`） | JSON `{"version":3,"walletStamp":"…","sites":[...]}` | 结构探测缓存：启动时先比对 `walletStamp`（Wallet APK 路径 : 修改时间 : 长度），相同则直接复用 `sites`（含空列表——探测不到位点时的负缓存，不再每次冷启动重扫 dex）；不同或探测算法版本变化才重新扫描 dex 并写回；APK 路径不可读时回退用 `AutoHookSites.resolves()` 逐条反射校验；Hook 只写这个文件，不改 `config.json` |
| `artworks/<hash>.png` | App | Hook / Wallet 图片加载库 | PNG（Base64 传输、落盘前解码为二进制） | `<hash> = sha256("$designId:${spec.updatedAt}")`；另有 `__privacy.png`、`__demo.png` 两个全局模式资源 |

- `BridgeStore` 是这套协议的唯一实现：Hook 侧用 `LocalFs`，App 侧用 `RootFs`，两侧共用同一份 JSON 序列化与反序列化代码；
- App 侧通过 `su` 写文件，内容经 **stdin 管道**传入子进程（`cat > file` / `base64 -d > file`），既避免 shell 引号与换行损坏，也不受 Linux 单参数 128 KB 上限约束——接入照片或大图后同样可写；
- `status.json` 在 Hook 安装开始时即写 `loading`，因此 Wallet 冷启动阶段也能在状态页看到进展。

---

## 界面

Jetpack Compose + **ApkUiKit 0.12.1** 打底，四个底栏页签：**状态 / 卡片 / 时间线 / 设置**；底栏为悬浮胶囊 `FloatingCapsuleBar`，支持实时模糊的设备可开启磨砂玻璃效果。

**界面动效**：全部动效统一遵循系统「移除动画」与 ApkUiKit `motionEnabled()` / `motionDuration()`，关闭后直接瞬切。页签切换用 `AnimatedContent`（新页上移淡入 260ms、旧页淡出 150ms），每个页签各有独立的 `PageColumn` 与 `SaveableStateProvider`，切回时保留原滚动位置；卡片与时间线列表项通过 `animateItem` 在搜索 / 筛选变化时平滑增删移动；`WcCardArt` 换图与编辑器预览在旧帧、新帧之间 `Crossfade`，加载占位为流光骨架（`SkeletonBlock`）；`WcHero` 同心圆缓慢漂移并有一道斜向高光扫过、底部加暗角，`WcHeroTag` 圆点带呼吸光环；`WcMetricTile` 与 `HeroStat` 的数值用 `MorphDigits` 逐位滑动；`WcTemplateTile` 按压缩放回弹，选中态底色、描边宽度与文字色平滑过渡，模板缩略图渲染完成后淡入；设置页的隐私素卡色块按下回弹、选中时放大并渐显高亮描边与对勾；底栏显隐、加载指示器（`WcSpinner`）同样在动效关闭时停止动画或直接切换。

| 页面 | 内容 |
|---|---|
| **状态** | 标题与「重新检测」；`WcHero` 品牌渐变结论卡（`WcHeroTag` + 结论 + 说明文案 + 检查 / 替换 / 卡面入口胶囊统计，Wallet 更新且卡面入口失效时顶部告警；读不到配置 / 模块状态 / 已识别记录时分别显示「读取卡面配置失败」「读取模块状态失败」「读取已识别记录失败」提示条，说明下方数量可能不完整且已有数据未被改动，模块状态读不到时结论也显示「读取模块状态失败」）；2×2 指标瓦片（`WcMetricTile`，数值随统计变化逐位滑动：ROOT / 卡面入口（已就绪 / 待处理）/ 已换肤卡片 / 已识别卡面（按 `sha256` 去重），指标与检查项由一次 `su` 批量读回的界面快照驱动）；「检查项」`GroupCard`（Root 权限 / LSPosed 模块 / 卡面入口 / 替换统计（已检查 / 已替换次数与最近替换 URL）/ Wallet 版本）；「替换趋势」平滑折线图（入场生长动画、最新采样点脉冲，尺寸随屏幕密度缩放并留出边距，首尾圆点与脉冲光环不会被裁切）；「反馈」`GroupCard`（记录 / 分享 / 复制诊断报告、最近状态更新、重启 Wallet、清空已识别记录、一键修复） |
| **卡片** | 标题「从 Google Wallet 识别到 N 张卡面」与「重新扫描」（读不到配置时标题与结论文案改为「读取失败 / 暂时读不到卡片列表」，读不到已识别记录时改为「读取已识别记录失败 / 暂时读不到已识别记录」；配置刷新失败但保留旧列表时显示横幅说明当前是上次读取的结果，识别记录部分损坏时显示横幅提示列表与已换肤计数可能不完整，首次加载失败时显示说明与「重新读取」按钮；旧版本按原始 URL 摘要保存的卡片映射仍按实际存储键显示与操作，回退、还原、标签、隐藏、轮换、编辑器与批量套用都不会另外新建第二条映射）；批量套用内置设计（先选模板与槽位）、一键隐私素卡；已识别卡片区含 **`StyleSearchField` 搜索**（卡名、标签或卡面地址）、**`SegmentedTabs` 状态筛选**（全部 / 已换肤 / 原图）、**`StyleChip` 类型筛选行**（识别到多种卡类型时出现：全部类型 / 支付卡 / 公交卡 / 票券 / 未知类型）与 **`StyleChip` 标签筛选行**；卡片列表（类型标签、`#标签`、已隐藏 / 轮换标记以胶囊排列，窄屏自动换行；`sha256` 前 8 位与 `context`、列表/刷卡已映射设计、「已换肤 / 原图」`StatusTag`、「选择卡面 / 回退 / 还原」；未套用设计的卡片通过 `OriginalArt` 从该卡的原卡面 URL 下载缩略图并缓存在 App 私有 `cacheDir/originals/`，失败时回退占位图；缩略图加载中显示流光骨架，换肤 / 还原时旧图与新图交叉淡入，图面叠加斜向高光与底部渐隐）；`StyleBottomSheet` 含推荐模板、单卡隐藏开关、槽位选择、10 套模板网格（瓦片按压缩放、选中态平滑过渡）、素材库入口、自定义设计入口、标签与多设计轮换 |
| **时间线** | 「清空本地时间线」；最近事件列表（标题、`TimelineKind` 标签、详情、时间），记录换肤、还原、备份与状态变更，最多保留 200 条 |
| **设置** | 顶部模块状态卡（`StatusTag` + 包名 + `BuildConfig.VERSION_NAME`，模块状态读不到时标签显示「读取模块状态失败」并提示）；分区卡：外观（外观与配色）、自动化（自动适配卡面入口 / 隐私素卡 / 新卡自动换肤 / 自愈巡检 / 自动本地备份）、场景规则（深色自动换肤 / 每天定时 / 周末定时 / 每日轮换 / 充电中换肤 / 低电量换肤，摘要显示当前使用的设计）、规则优先级与设计（多条规则按顺序排列，可上移 / 下移，可为单主题规则更换任意设计）、隐私与安全（应用锁 / 防截屏 / 隐私素卡颜色，色块按下回弹、选中态平滑过渡）、数据（设计管理 / 导出备份文件 / 导入备份文件 / 自动备份（查看并一键恢复最近备份） / 配置快照到时间线 / 单次写入（OneShot） / 立即自愈巡检 / 还原全部原图）。读不到卡面配置时先显示「读取卡面配置失败」提示条与「重新读取」按钮，依赖配置的 9 个开关全部禁用，隐私素卡颜色显示「暂时无法读取当前颜色」且色块不可点，设计管理标题显示「设计管理（读取失败）」；导出备份与配置快照都重新读取配置，读不到时提示失败且不写入任何内容 |

> 所有 `su` 读写（读取状态、合成与写入卡面、重启 Wallet）都在 `Dispatchers.IO` 执行，页面先渲染标题与「正在读取…」占位，完成后再显示数据；连续点击会由 busy 标记拦截，避免重复触发。

**外观与配色**（`StyleBottomSheet`）：设计语言（`ApkUiStyle`：COUI / MIUIX / Mochi / Material）、深浅色（`ColorMode`）、磨砂悬浮底栏、`StyleColorPicker` 主题主色、恢复默认外观（COUI + 跟随系统）。外观设置由 `AppearancePrefs` 持久化，默认即 COUI。

**反馈**：操作结果统一经 `ToastHost` 提示；结论、检查项与卡片状态使用语义 `StatusTag`（`StatusLevel.OK / INFO / WARN`）。

---

## 可选功能

### 隐私素卡

「卡片」页「一键隐私素卡」或「设置 → 自动化 → 隐私素卡模式」把 `globalMode` 切到 `privacy`，`ArtworkResponder` 在单卡映射之前直接返回 `artworks/__privacy.png`（`#262A32` 纯色），所有卡面统一为无徽标、无卡名的素卡；再次切换回 `normal` 即恢复原映射。

> `demo` 模式（`#1E3A5F` 底色 + `DEMO` 字样）已实现于协调器与决策层，界面暂只暴露 `privacy`。

### 批量套用与还原

- **批量套用内置设计**：先在面板选择槽位与模板，再对已识别记录去重后的全部卡片执行一次 `applyBatch()`：按不同输出摘要发布卡面图片，一次性写入配置，只触发一次自动备份、只重启一次 Wallet，并往时间线写入一条汇总事件（不再逐张 `apply()` 产生 N 份自动备份、N 次重启与 N 条事件）；
- **单卡还原**：「卡片」列表中「还原」会移除该卡的 `cards` 映射并重启 Wallet；
- **还原全部原图**：「设置 → 数据」清空全部 `cards` 映射并把 `globalMode` 复位为 `normal`，设计定义保留以便重新启用。

每次套用与还原都会写入本地时间线，并触发 `am force-stop` 让 Wallet 下次冷启动时重新加载卡面。

### 新卡自动换肤

「设置 → 自动化 → 新卡自动换肤」开启后，`ArtworkResponder` 在未命中 `cards` 映射且上下文不是 `auto` 时，回退到 `config.designs` 中第一个 `builtin_*` 设计（默认 `builtin_gradient`）；开启时若不存在内置设计，协调器会自动创建并发布 `builtin_gradient` 的卡面图片。整个回退发生在 Hook 进程内，**不依赖 App 常驻或后台任务**。

> 该回退刻意跳过 `auto` 上下文：自动位点会看到 Wallet 内所有图片，若不排除会把非卡面图片也替换掉。

### 设计编辑器：照片、参数、预览、双槽位与配方

「卡片」页选中卡片 →「选择卡面」→ 先选槽位（列表 / 刷卡 / 两者）→「自定义设计」，打开 `DesignEditorScreen`：

| 能力 | 说明 |
|---|---|
| **照片导入** | `ActivityResultContracts.GetContent` 选图，复制到 App 私有目录 `files/designs/src_*.img`，写 `DesignSpec.sourcePath`；合成器按 Lanczos3 缩放到卡面尺寸 |
| **模板切换** | 10 套内置模板随时切回，与照片互斥 |
| **参数调节** | 亮度（0.5–1.5）、阴影（0–0.6）、显示卡名与卡名文字（最多 24 字）写入 `DesignSpec`，合成器直接消费；卡名输入与渐变起止色盘整体各记为一步撤销 |
| **实时预览** | 每次参数变化在 `Dispatchers.IO` 调用 `ArtworkComposer.composeCard(spec, cardKey, targetWidth = 720)` 生成预览帧（720px 对屏幕预览足够清晰，拖动滑块更跟手），确认后再按全尺寸保存与导出；拖动色盘或滑杆时等手停下来约 120ms 再合成，快速连续变化只合成最新一帧 |
| **原卡徽标** | 「保留原卡徽标与圆角」下载原卡面后，可用「徽标保留比例」裁剪顶部通栏，或「手动框选徽标区域」在原卡面上直接拖拽（框内拖动移动、四角手柄缩放、框外拖动重画，每次拖动记为一步撤销）；框选结果存为归一化矩形 `DesignSpec.badgeRegion`，合成时按同一矩形裁出并叠回原位，「恢复顶部通栏」可清除；原卡面经同目录临时文件下载完成后再原子替换到位，下载期间再次切换开关会丢弃过期的下载结果，本次会话已下载且可解码的原卡面重新开启时直接复用，开启、复用与关闭都会记一步撤销 |
| **双槽位** | 套用目标为 `list` / `tap` / `both`，分别写 `listDesignId` / `tapDesignId` |
| **设计配方** | 「复制配方」把参数导出为剪贴板上的配方文本；「粘贴配方」校验后整体替换编辑器状态：回填模板、亮度、阴影、卡名、色标、渐变、光泽、描边、图层与打码，渐变色与描边宽度直接取配方值，照片、原卡保留、主色叠加、颜色变换、旋转翻转与徽标区域等配方不含的项目全部复位，方便分享与迁移 |
| **保存并套用** | 生成 `custom_<时间戳>` 设计 → 发布 `artworks/<hash>.png` → 写映射 → 重启 Wallet |

### 模板库与自定义双色渐变

`DesignCatalog` 提供 10 套程序化底图（全部为本项目自有实现，不包含 ZetaCard 的内置素材），编辑器与卡片页按网格选择：

| 类别 | 模板 |
|---|---|
| 自定义渐变 | `gradient` 双色渐变：编辑器用两个 `StyleColorPicker` 选起止色，角度滑杆 0–360°，写入 `DesignSpec.gradientStart` / `gradientEnd` / `gradientAngle`，合成时由 `DesignCatalog.renderGradient()` 绘制 |
| 质感渐变 | `mesh` 弥散（六处渐隐光斑）、`prism` 棱镜（渐变折光带 + 亮边）、`carbon` 碳纤（双色交替细编织 + 缎带高光）、`noise` 颗粒（粗细双层颗粒，固定种子） |
| 程序化图案 | `stripe` 条纹（明暗相间 + 光带）、`dots` 圆点（错位半调点阵，向右下渐隐）、`grid` 网格（双向渐隐线 + 交点节点）、`wave` 波浪（多层平滑波浪 + 半透明涌浪）、`diagonal` 斜切（暗带 + 高光刃线 + 回声线） |

真实银行卡卡面可通过「素材库」在线获取（见下节）或自行导入照片；编辑器内「素材库」按钮与卡片面板「从素材库选图」入口共用同一套素材库面板。

### 在线卡面素材库（Cardentify / CardArt）

两个数据源都只需要系统 `INTERNET` 权限（已在清单中声明），不引入第三方 SDK：

| 数据源 | 接口 | 说明 |
|---|---|---|
| **Cardentify** | `GET https://cards.no2.ac/api/cards` | 约 934 张卡的完整 JSON 索引，本地缓存 24 小时（`cacheDir/library/cardentify.json`，可手动刷新）；按名称 / 发卡行 / 品牌 / 卡种 / 国家 / BIN 本地过滤；图片优先选非低清且来源为 Apple Pay 的版本（1536×969 PNG） |
| **CardArt** | `GET https://cardart.cc/api/search?q=` | 关键词在线搜索；缩略图用返回的 `w640.webp`，下载按 `w1536.webp` → `w1024` → `w640` → `/c/<id>/download` PNG 顺序回退 |

- 选中「使用」时只下载**单张**图片到 `files/library/<来源>_<id>.img`，随后自动进入设计编辑器（底图即该卡面，可继续调亮度 / 阴影 / 打码 / 保留原卡徽标等）；
- 列表缩略图按内存 LRU（上限 64 张）缓存，解码时按 360px 宽度降采样，避免整张卡面进内存；
- 失败静默降级：Cardentify 拉取失败时若有陈旧缓存继续使用；CardArt 搜索失败只提示错误，不影响本地模板与已有设计；
- 面板固定展示来源与版权提示（`ApkUiNotice`，WARNING 语气）：两站素材仅供个人学习交流使用、严禁商用，卡面版权归发卡行或上传者；
- 面板使用 ApkUiKit 组件搭建：`SegmentedTabs` 切换来源、`StyleSearchField` 搜索、`StyleFilterChipRow` 品牌 / 卡种筛选、`ApkUiAdaptiveGrid` 双列卡片网格、`SkeletonBlock` 加载占位、`ApkUiErrorBlock` 失败重试、`EmptyState` 空态与 `ApkUiLoadMoreFooter` 分页；卡片角标为 `Pill`。

### 图层样式、贴纸、照片编辑与局部打码

- **文字样式**：`LayerSpec` 支持 `bold`、`shadow`、`align`（左 / 中 / 右）与 `typeface`（`sans` / `serif` / `monospace` / `cursive`）；合成器按 `align` 用 `measureText` 计算起点，`shadow` 启用 `setShadowLayer`；
- **图片贴纸图层**：`LayerSpec.kind = "image"` + `imagePath`；编辑器「加贴纸」经 SAF 选图复制到 `files/stickers/`，合成器按 `x / y / scale / rotation / alpha` 绘制；所有图层（文字 / 色块 / 圆点 / 贴纸 / 内置贴纸）统一支持 `rotation`（0–360°）绕锚点旋转；
- **内置矢量贴纸**：`LayerSpec.kind = "sticker"` + `text`（贴纸 id）；`StickerCatalog` 用 Path 程序化绘制 12 款贴纸（星星 / 闪光 / 爱心 / 皇冠 / 闪电 / 小花 / 钻石 / 月亮 / 叶子 / 太阳 / 盾牌 / 对勾），占位与导入贴纸一致（卡宽 30% × `scale`），只存 id 不存位图，任意输出分辨率都清晰，并随图层旋转与不透明度生效；选中贴纸图层后，面板下方另有「更换贴纸」一行，当前贴纸高亮，点另一款即可就地换款，位置、缩放、旋转与不透明度保持不变，每次换款记一步撤销；
- **照片编辑**：`DesignSpec.photoRotation`（0/90/180/270）与 `photoFlip`；`ArtworkComposer.preparePhoto()` 先翻转 / 旋转，再按卡面比例居中裁剪，最后 Lanczos3 缩放，避免照片拉伸变形；
- **光泽与描边**：`DesignSpec.shine` 叠加斜向高光带；`borderColor` / `borderWidth` 沿圆角边缘绘制描边，编辑器提供 5 色预设与宽度滑杆；
- **撤销 / 重做**：编辑器维护 20 步快照栈，模板切换、图层 / 打码增删、图层排序 / 复制、图层换款、文字样式切换（粗体 / 阴影 / 对齐 / 字体 / 颜色）、照片旋转翻转、导入照片、改回模板、显示卡名、照片主色叠加、防混淆色标、光泽、描边开关与颜色、粘贴配方等离散操作前自动入栈（重复点当前选项不记）；卡名输入与渐变起止色盘在连续调色 / 输入期间只保留起始快照，整段修改合为一步撤销，并在下次离散操作、撤销重做或收起时提交；亮度 / 阴影 / 渐变角度 / 描边宽度 / 徽标比例，以及图层位置 / 缩放 / 不透明度 / 旋转 / 字号和打码区域位置 / 大小滑杆，都在一次拖动结束时入栈一步；
- **退出确认**：编辑器记录进入时的基线快照，做过实际修改后点「取消」、下滑或返回会先弹出「放弃当前修改？」确认；只切换图层 / 打码选中项或「预览原图」不算修改，确认放弃才会关闭编辑器。
- **图层排序、复制与拖动**：图层列表按叠放顺序显示（最上层在前），选中图层后可用「上移 / 下移 / 复制」调整叠放先后或生成带「副本」后缀的副本并自动选中，移动与复制都可撤销；选中图层时可直接在上方预览图上拖动来移动该图层（按卡面宽高比例换算到 0–1 锚点，松手记一步撤销），「预览原图」对比时拖动不生效；
- **图层自定义颜色**：除 6 个预设色外新增「自定义」色盘（`StyleColorPicker`），可拖选任意颜色；一次调色整体记为一步撤销，点「自定义」收起、切换图层或执行其他编辑时提交，内置贴纸仍使用自带配色；
- **大图降采样**：合成卡面前先读取本地照片与图片贴纸的尺寸，按目标卡面 / 绘制尺寸以 2 的幂降采样解码（`inSampleSize`），避免大尺寸原图整张进内存；照片旋转 90° / 270° 时按交换后的宽高计算所需像素，绘制结束后立即回收临时位图；编辑器导入照片后提取主色时也先按尺寸降采样到至少 48px 再解码，不会把整张大图读进内存。
- **局部打码**：`DesignSpec.mosaicRects` 是一组相对坐标矩形（`x / y / w / h` 0–1）；合成器在底图与主色叠加之后、图层之前对每个区域做块状马赛克（`pixelateRegion`，块大小为区域短边 1/6，最小 8px）；
- **原图对比**：下载原卡图后可开启「预览原图」，在合成结果与原始卡面之间切换查看；
- **主色一键渐变**：导入照片提取主色后，可一键以「主色 → 提亮 40% 的辅色」生成自定义双色渐变模板。

### 深色自动换肤与定时 / 每日轮换

场景规则以 `config.rules` 记录，在 Hook 进程内按顺序求值（隐私模式之后、单卡映射之前），第一条命中且卡面图片存在的规则生效：

| 规则 | 触发条件 | 默认参数与设计 | 设置入口 |
|---|---|---|---|
| **深色自动换肤** | 系统夜间模式（`Resources.getSystem().configuration.uiMode`） | 默认设计 `builtin_carbon`（碳纤） | 设置 → 场景规则 → 深色自动换肤 |
| **定时换肤** | 本地时间落在 `windows` 任一窗口内（`"start-end"` 分钟数，支持跨午夜） | `1320-420`（22:00–07:00），默认设计 `builtin_carbon` | 设置 → 场景规则 → 定时换肤（每天 22:00–07:00） |
| **周末定时换肤** | 同上，但 `daysMask` 仅周六/周日（`0b1100000`） | 周六日 22:00–07:00，默认设计 `builtin_carbon` | 设置 → 场景规则 → 周末定时换肤 |
| **每日轮换** | 按 `LocalDate.now().toEpochDay() % themes.size` 选设计 | 10 套内置设计 `builtin_gradient` … `builtin_prism` | 设置 → 场景规则 → 每日轮换 |

- `daysMask` 以周一为 bit0、周日为 bit6，共 7 位；跨午夜的窗口按**起始日**判定星期（凌晨 01:00 属于前一天开启的窗口）；
- 规则按 `rules` 顺序求值，第一条命中且卡面图片存在的生效；设置页「规则优先级与设计」按这个顺序列出全部规则，可用「上移 / 下移」调整先后（纯函数 `shiftRule()`，已在最前 / 最后时不动）；开关或更换规则设计通过 `upsertRule()` 原位替换，不会改变规则原来的位置；
- 深色、定时、周末定时、充电中与低电量规则可在「规则优先级与设计」中点「更换设计」，从全部已保存设计（内置与自定义）中任选其一（`coordinator.setRuleTheme()`）；切换规则开关时保留已有选择，只有原设计已不存在时才回退默认内置设计并由 `ensureRuleDefaultDesign()` 补建；每日轮换固定在内置设计之间轮换，不能只换成单个设计；
- 开启规则时协调器会自动创建缺失的默认内置设计并通过 `healLocked()` 发布所需卡面图片（包括选中的自定义设计）；关闭后对应规则 `enabled = false`，恢复原有映射；
- 更换规则设计与调整优先级同样会触发自动备份、停止 Wallet，并在时间线记录「已更换…的设计」「已调整规则优先级」。

### 充电 / 低电量场景规则

| 规则 | 触发条件 | 默认设计 | 实现 |
|---|---|---|---|
| **充电中换肤** | 电池目录的 `status` 为 `Charging` / `Full` | `builtin_prism`（棱镜） | `responder.isCharging()`，读不到按未充电处理 |
| **低电量换肤** | 电池目录的 `capacity` 在 0–100 且 < 20 | `builtin_carbon`（碳纤） | `responder.batteryLevel()`，读不到返回 -1 不触发 |

两条规则都在 Wallet 进程内直接读取 `/sys/class/power_supply` 下的文本（无需权限），在设置 → 场景规则中开关，开启时自动创建并发布默认设计图片；与其它单主题规则一样，可在「规则优先级与设计」中更换为任意已保存或自定义设计。电池目录先按 `type` 文件为 `Battery` 的条目识别，读不到时回退到常见名称 `battery` / `Battery` / `BAT0` / `BAT1` / `bms`；仍读不到对应属性时按未充电 / 电量未知处理，并以 10 分钟为间隔记录一条日志，不会刷屏。

### 单卡隐藏与每卡多设计轮换

- **单卡隐藏**：`CardDesign.hidden = true` 时，`resolve()` 在查表命中该卡后直接返回 `artworks/__privacy.png`，其余卡片不受影响；`coordinator.setCardHidden()` 写入配置，卡片面板提供开关，列表摘要显示「已隐藏」；
- **每卡多设计轮换**：`CardDesign.rotateDesignIds` 保存该卡参与轮换的设计 id 列表；`resolve()` 优先于 `listDesignId` / `tapDesignId`，按 `LocalDate.now().toEpochDay() % size` 取当天设计；卡片面板可多选全部 10 套内置模板并保存轮换，协调器负责创建并发布对应内置设计图片。

### 卡类型识别与推荐模板

`ArtworkKeys.kindOf(url)` 按 URL 关键字识别 `TRANSIT`（transit / ipass / octopus）、`PASS`（ticket / boarding / event）与 `PAYMENT`；卡片列表摘要显示 `[公交]` / `[票券]` / `[支付]` 类型标签，卡片面板顶部给出推荐模板按钮（公交 → `mesh`，票券 → `prism`，其他 → `gradient`），一键套用。

### 相似卡防混淆

设计编辑器中的「相似卡防混淆色标」开启后（`DesignSpec.accentFromCard = true`），合成器会在卡面右上角绘制一枚胶囊色标，色相由 `cardKey` 的 SHA-256 首字节决定——同一张卡每次生成颜色一致，不同卡片自动不同。作品文件名也随之变为 `sha256("$designId:$updatedAt:$cardKey")`（`ArtworkKeys.artworkHash()`），App 合成与 Hook 查找使用同一公式。

### 多图层与照片主色叠加

- **图层**：`LayerSpec` 支持五种 `kind`——`text`（文字，`size` 为占卡高比例）、`shape`（圆角色块）、`dot`（圆点）、`image`（SAF 导入的图片贴纸，`imagePath` 指向私有目录）、`sticker`（内置矢量贴纸，`text` 存贴纸 id），均可调 `x` / `y` / `scale` / `alpha`，其中 `text` / `shape` / `dot` 另可调 `color`；设计编辑器提供「文字 / 色块 / 圆点 / 贴纸」按钮与「内置贴纸（12 款）」面板，点选即加为图层，选中后滑杆调节、预设或自定义颜色、上移 / 下移 / 复制与删除，并可直接在预览图上拖动选中图层；贴纸图层可在面板内直接换款（当前款高亮，换款保留位置与大小并支持撤销）；设计配方同步包含图层列表；
- **照片主色叠加**：导入照片时对 24×24 缩略图统计中间调像素均值得到主色（跳过过亮/过暗像素），编辑器显示 `#RRGGBB` 并可开关「叠加照片主色」，开启后 `DesignSpec.tintColor` 驱动合成器在卡面右下角叠加一层半透明主色渐变。

### 原卡保留换肤

设计编辑器的「保留原卡徽标与圆角」开启后，App 通过 `INTERNET` 权限下载当前卡片的原始卡面到 `files/originals/<cardKey>.img`（`HttpURLConnection`，8s 连接 / 12s 读取超时）：

- 原图作为 `original` 传入 `ArtworkComposer`，以 `DST_IN` 保留圆角与透明区；
- 未手动框选时，原图顶部通栏裁剪为 `badgeOverlay`（高度比例由 `DesignSpec.badgeTopFraction` 控制，默认 24%，编辑器可在 8%–50% 之间滑动），按卡面宽度等比缩放叠回，保留发卡行徽标；
- 也可在编辑器里「手动框选徽标区域」：直接在原卡面上拖拽出要保留的矩形（框内拖动移动、四角手柄缩放、框外拖动重画），归一化坐标写入 `DesignSpec.badgeRegion`，合成器按同一矩形从原图裁出并叠回原位，不再拉伸成通栏；「恢复顶部通栏」清除该字段即回到顶部比例模式。几何计算集中在 `BadgeRegionMath`（夹紧、最小边 6%、任意角点拖拽、命中测试与像素裁剪），随配置一起持久化；
- 下载先写同目录的 `.tmp` 临时文件，完整收到且非空后才重命名覆盖目标（重命名失败时先删旧文件再试），中途断开不会留下半截原图被当成有效文件；
- 每次切换开关都会递增下载序号：下载过程中再次切换（关闭，或关闭后重新开启）时，先前任务的返回结果会被直接丢弃，不会把开关或路径改回旧状态；
- 关闭时保留已下载的文件，本次编辑器会话内再次开启会先校验文件能被解码，可用就直接复用，不再重复下载；
- 开启（下载完成时）、复用与关闭都会写入撤销栈，撤销可回到切换前的状态；
- 下载失败会回退关闭开关并提示（部分卡面 URL 可能依赖 Wallet 登录态或已过期）；
- `DesignSpec.originalPath` 与 `preserveOriginalBadge` 一并写入共享配置，重新合成时同样生效。

### 自动探测卡面入口

「设置 → 自动化 → 自动适配卡面入口」写入 `config.json` 的 `autoImageLoaderHook`（默认开启；旧配置里显式关闭的保持关闭）。开启后 `WalletArtHook` 每次 Wallet 启动时先尝试内置的 Glide / Coil 入口；对 Glide 被 R8 重打包的 Wallet，再由 `AutoHookSites.probe()` 读取进程自己的 APK 并解析 `classes*.dex`，**按类结构而不是类名**筛选图片请求构建器：

| 步骤 | 实现 |
|---|---|
| 定位 APK | `ClassLoader.getResources("AndroidManifest.xml" / "classes.dex")` 解析 `jar:file:` 路径，失败时回退 `/proc/self/maps`（`DexClasses.apkPaths`） |
| 解析 DEX | 纯 Kotlin 最小 DEX 读取器（`DexClasses`）：string / type / proto / method id 与 `class_data` 的 ULEB128，不引入 DexKit |
| 结构筛选 | 同时存在 `(Object) → 自身` 与 `(String) → 自身` 的实例 setter；**strict** 还要求类中有参数含 `ImageView` 的方法，**relaxed** 还要求有 `(Bitmap 或 Drawable) → 自身` setter；strict 为空才退回 relaxed；通过反射确认的候选达到 8 个后停止继续尝试 |
| 反射确认 | 类必须是 public 具体类，返回类型满足 `returnType.isAssignableFrom(clazz)`；收集所有 `(Object)` 与 `(String)` setter，Object 排在前面，生成 `replaceMode = arg`、`urlArgIndex = 0`、`context = auto` 的位点 |
| 缓存与失效 | 结果写入 `auto-hooks.json`（`version` + `walletStamp` + `sites`）。下次启动先比对 `walletStamp`（Wallet APK 路径、修改时间与大小）：相同则直接复用缓存——**包括空列表负缓存**，当前版本探测不到位点时不会每次冷启动都重扫 dex；stamp 变化或版本号变化才重新扫描 dex 并把结果（含空列表）写回；APK 路径读不到时回退用 `AutoHookSites.resolves()` 逐条反射校验；探测抛异常时不写缓存 |

- **内置候选优先**：`com.bumptech.glide.RequestBuilder#load(String)`、`RequestManager#load(String)`、`RequestBuilder#load(Object)`、`coil(.3).request.ImageRequest$Builder#data(Object)`；另有 `android.net.Uri#parse(String)` 以 `observe` 模式只记录 URL，不修改参数；
- 只挂载实际存在的类与方法；与手动 `hookSignatures` 重复的签名自动跳过，手动位点照常安装并作为兜底；
- 自动位点统一使用 `context = "auto"`：只处理已在本机映射过的卡片，或来自 Google 图片 CDN（`googleusercontent.com` / `ggpht.com`）的卡面地址；只有这些受跟踪的地址才会被记录为已识别、被全局隐私 / 演示模式与场景规则替换，其他主机上的图标、插画与仅仅扩展名像图片的地址一律原样放行，不对未映射图片套用 `autoSkinNewCards`；候选卡面地址仍按冷却合并写入已识别记录，供「卡片」页识别新卡；
- `status.json` 的 `autoSites` 记录本次挂载的自动位点，`message` 形如「已挂载 3 个卡面入口（配置 0 · 自动 3，97 ms）」；这些字段只用于诊断报告与日志，界面只显示「卡面入口 已就绪 / 待处理」；
- 日志（tag `WalletCanvas`）：`auto probe: apks=… strict=… relaxed=… sites=… in N ms`、`auto probe candidate: <class> setters=…`、`auto probe sites: …`；命中缓存时为 `auto probe: reusing N cached site(s)`，Wallet 构建变化重扫时为 `auto probe: Wallet build changed, rescanning (cached N site(s))`，首次或版本升级重扫时为 `auto probe: scanning Wallet build`；
- **实测（Wallet 26.46.1021153640，5 个 dex 共 53,118 个类）**：Glide / Coil 已被 R8 重打包（`com.bumptech.glide.*` 类不存在），结构探测 strict 唯一命中 `pcm`，其 `f(Object)`、`i(Object)`、`g(String)` 三个 setter 都委托到 `i(Object)`；清空手动位点、只保留卡片映射后重开 Wallet，自动挂载 3 个位点（探测耗时约 95–105 ms），Krak 卡（MAz 卡面）仍正常显示 Diagonal 设计。该结果完全来自运行时 dex 结构，仓库中没有任何混淆名常量；
- **提示**：自动探测依赖当前版本仍保留图片请求构建器的上述形态；如果 Wallet 未来把加载链改成不再具备这些 setter，探测会返回空列表，此时直接编辑 `config.json` 的 `hookSignatures` 兜底即可。

### 位点兜底与内部诊断（进阶）

界面**不再展示或编辑 Hook 位点**（类名、方法名、位点列表、推荐位点、位点数），这些信息只保留在内部状态与诊断数据里，普通使用无需关心。确需兜底或反馈问题时：

- `status.json` 的 `autoSites` / `suggestedSites` 分别记录本次挂载的自动位点与内置 Glide / Coil 候选的调用栈推荐，`message` 形如「已挂载 3 个卡面入口（配置 0 · 自动 3，97 ms）」；
- 「记录诊断报告」生成的内容包含 `state`、`sites`、`replace`、`autoImageLoaderHook` 等字段，可在时间线里查看或复制反馈；
- **手动位点兜底**：直接编辑 `config.json` 的 `hookSignatures` 数组，每项按 `HookSignatureSpec`（`className` / `methodName` / `parameterTypes` / `urlArgIndex` / `replaceMode` / `context` / `enabled`）填写，保存后重启 Wallet 生效；与自动位点重复的签名会自动跳过；
- **调用栈推荐**（`WalletArtHook.captureSuggestion()`）：仅当内置 Glide / Coil 候选位点（`AutoHookSites.isBuiltinCandidate`）命中已映射的卡面 URL 时，反射 Wallet 栈帧生成候选签名，最多保留 3 个写入 `suggestedSites`，供诊断参考，不再在界面提供「采用」操作；
- 定位方法见 [`docs/M0-探针指南.md`](docs/M0-探针指南.md)。

### 快捷设置磁贴与自愈巡检

- **快捷设置磁贴**：`PrivacyTileService` 提供「隐私素卡」磁贴，点按即在 `privacy` / `normal` 之间切换（后台线程经 `ArtworkCoordinator.setGlobalMode` 写配置并重启 Wallet），磁贴状态与标签随当前 `globalMode` 更新；配置读不到时磁贴显示不可用与「隐私素卡 · 读取失败」，不再把读取失败当作「已关闭」；
- **自愈巡检**：`ArtworkCoordinator.selfHeal()` 遍历所有卡片映射引用的设计、`builtin_*` 内置设计以及 `privacy` / `demo` 全局资源，校验对应 `artworks/<hash>.png` 是否存在，缺失时按 `DesignSpec` 重新合成并写入；
  - 开启「设置 → 自动化 → 自愈巡检」后，每次打开 App 在 `Dispatchers.IO` 自动执行一次；
  - 「设置 → 数据 → 立即执行自愈巡检」可手动触发，结果写入时间线（检查 N 项，修复 M 项）。

### 版本历史、标签与批量套用

- **版本历史与回退**：每次 `apply()` 把之前的槽位映射编码为 `"listId|tapId"` 追加到 `CardDesign.history`（最多 5 条）；卡片行出现「回退」按钮，调用 `coordinator.rollback()` 恢复上一版映射并重启 Wallet；
- **卡片标签**：卡片底部面板可给映射卡片设置标签（最多 16 字，写入 `CardDesign.tag`），列表摘要显示 `#标签`，搜索框同时匹配标签；
- **批量套用升级**：点击「批量套用内置设计」先弹出面板选择槽位（列表 / 刷卡 / 两者）与 10 套模板之一，确认后由 `coordinator.applyBatch()` 一次性应用到全部已识别卡片：只写一次配置、只自动备份一次、只重启一次 Wallet，时间线记一条「已批量套用设计」汇总事件；纯函数 `mergeBatchCards()` 负责逐卡更新槽位、追加历史、保留标签 / 隐藏 / 轮换并递增版本号，空键与重复键会被忽略；
- **自动本地备份**：`StateStore.writeBackup()` 通过 MediaStore 把配置快照写入 `Download/WalletCanvas/backups/walletcanvas-backup-<ts>.json`，保留最近 10 份；默认开启，可在设置 → 自动化关闭。套用、批量套用、回退、单卡还原、还原全部原图、删除设计、深色 / 定时 / 周末定时 / 每日轮换 / 充电中 / 低电量规则开关、更换规则设计、调整规则优先级与导入备份成功后触发（全局模式、保存或重命名设计、卡片标签 / 隐藏 / 轮换与隐私色设置不触发）；写入失败时会删除未写完的备份条目、在时间线记录「自动备份失败」，并在对应操作提示后追加「但自动备份失败，请检查存储空间」；未开启备份不算失败。设置 → 数据 → 自动备份打开 `AutoBackupSheet`，按时间倒序列出下载目录中最近 10 份备份的时间与大小，点「恢复」并确认后经 `coordinator.importConfig()` 整体替换当前配置（卡片、设计、规则与全部设置）、重新发布卡面并停止 Wallet，重新打开后生效；读取失败或内容无法识别时不做任何修改，列表可随时刷新。

### 设计管理页与设计包

「设置 → 数据 → 设计管理」打开 `DesignManagerScreen`：

- 列出 `config.designs` 中全部已保存设计（按 `updatedAt` 倒序），显示 `id`、模板与被多少张卡引用（`listDesignId` / `tapDesignId` / `rotateDesignIds`）；
- 支持重命名（`coordinator.renameDesign`）与删除（`coordinator.deleteDesign`，同时清理所有卡片槽位、轮换列表、历史与相关规则中的引用，只指向该设计的规则一并移除；删除的是新卡自动换肤使用的内置设计时同时关闭该开关并同步设置页；重启 Wallet 并触发自动备份）；删除前弹出确认，提示该设计正被多少张卡套用及删除后果，删除结果里写明停用的规则数与是否关闭了新卡自动换肤；重命名、删除、导入等操作完成后弹窗内的设计列表立即刷新；读不到配置时弹窗显示「读取设计列表失败」与「重新读取」，导出 / 导入按钮禁用，导出时也不会把空内容当成成功；
- **设计缩略图与搜索**：每个设计左侧显示 84dp 宽的 `WcCardArt` 实时缩略图；列表上方提供 `StyleSearchField`，按设计名称、模板名或 id 筛选（不区分大小写），没有匹配结果时给出提示与「清除搜索」按钮；
- **设计包导出**：`coordinator.exportDesignPack()` 输出 `{"walletcanvas.designs":1,"designs":[...]}`，经 SAF 保存为 JSON 文件；
- **设计包导入**：`importDesignPack()` 校验后合并进 `config.designs`，id 冲突自动追加 `_1`、`_2` 后缀；设计包只含参数，不含照片与原卡图。
- **操作前确认与即时刷新**：删除设计、状态页「清空已识别记录」、时间线「清空本地时间线」等不可撤销操作都会先弹确认框，写明影响范围（设计正被多少张卡套用、将清空的卡面数与记录条数、将删除的时间线条数）并可取消；重命名、删除、导入完成后弹窗内的设计列表立即刷新。

### 替换趋势折线图

状态页每次加载（`loadStatusSnapshot`）把当前 `resolveCount` / `hitCount` 交给 `StateStore.addHitSample()`，尾部相同的样本会被跳过；最多保留 30 条采样（`HitSample(ts, resolve, hit)`）。样本数 ≥ 2 时状态页显示「替换趋势」卡片，用 Compose `Canvas` 绘制替换率（`hit / resolve`）平滑折线与渐变填充并标注累计检查次数、替换次数与替换率；采样更新时曲线从基线生长、圆点弹入，最新采样点带脉冲光环（减弱动效下直接显示最终帧）。线宽、圆点半径与内边距均按 dp 换算并随屏幕密度缩放，首尾采样点与脉冲光环不会被画布边缘裁切。仅当状态文件读取成功时才写入采样：读不到状态时跳过本次记录，不会把一次读取失败画成跌到 0 的假断崖。

检查 / 替换次数在 Wallet 进程内按增量累加到 `status.json`：安装 Hook 时合并旧状态而不是清零，因此重启 Wallet 后继续累计；状态写入按进程内锁串行，单次写入失败时不推进已落盘基线，下次刷新会重试同一批增量，状态文件里已有的数值不会被进程内总数覆盖。

### 隐私与安全：应用锁、防截屏、隐私素卡颜色

- **应用锁**：`StateStore.appLockEnabled` 开启后，`MainActivity` 在 `onCreate` / `onNewIntent` 通过 `KeyguardManager.createConfirmDeviceCredentialIntent()` 要求 PIN / 图案 / 生物识别验证，验证通过才渲染界面；设备未设置安全锁时自动跳过；
- **防截屏**：`StateStore.secureScreen` 开启后在当前 Activity 窗口设置 `FLAG_SECURE`，阻止截屏与最近任务缩略图，切换立即生效并在下次启动时重新应用；
- **隐私素卡颜色**：`BridgeConfig.privacyColor`（ARGB，0 表示默认 `#262A32`）作用于全局隐私模式与单卡隐藏；设置页提供 5 个预设色，`coordinator.setPrivacyColor()` 写入配置并重新生成 `artworks/__privacy.png`。

### 首次引导与一键修复

- **首次引导**：`StateStore.onboardingDone` 为 false 时，首次打开显示三步引导底部面板（启用模块与作用域 → 自动适配卡面入口 → 浏览卡片后套用设计），点「开始使用」后不再出现；
- **一键修复**：状态页「反馈」新增「一键修复（巡检 + 清空 URL + 重启 Wallet）」，依次执行 `selfHeal()`、清空 `seen.json`、强制停止 Wallet，并在 Toast 中回报巡检结果；同时新增「复制诊断报告」到剪贴板；
- **卡片标签筛选**：卡片页在搜索框与「全部 / 已换肤 / 原图」筛选下方增加标签筛选行（由已映射卡片的 `tag` 去重生成），可与搜索、状态筛选叠加。
- **卡片类型筛选**：同一筛选区在识别到多种卡类型时显示类型筛选行（全部类型 / 支付卡 / 公交卡 / 票券 / 未知类型），按卡面地址识别出的 `CardKind` 过滤，可与搜索、状态、标签筛选叠加；无结果时「清除筛选条件」一并复位类型筛选。

### 快捷方式、小组件与深链配方

- **App 快捷方式**：`res/xml/shortcuts.xml` 提供两个长按图标快捷入口——「隐私素卡」（`ACTION_TOGGLE_PRIVACY`，直接切换并提示）与「卡片」（`ACTION_OPEN_CARDS`，直达卡片页）；
- **桌面小组件**：`StatusWidgetProvider` + `widget_status.xml` 显示卡面替换状态（卡面替换生效中 / 等待打开 Google Wallet / 适配失败 / 等待等，不显示任何位点信息）与隐私素卡开关状态，按钮广播 `TOGGLE_PRIVACY` 一键切换；root 读写在 `goAsync()` 后台线程执行；卡面配置或模块状态读不到时分别显示「读取卡面配置失败」「读取模块状态失败」或「读取配置与状态失败」，点击切换时配置读不到或切换失败也会如实提示，不会显示成「等待打开 Wallet」或「隐私素卡已关闭」；
- **深链分享配方**：编辑器「分享配方链接」生成 `walletcanvas://recipe?data=<URL 编码的配方 JSON>`；`MainActivity` 解析 `VIEW` intent，`parseRecipe()` 校验后以 `imported_<ts>` 保存为设计并跳到卡片页。

### 文件级备份与 OneShot 界面

- **文件级备份**：「设置 → 数据 → 导出备份文件」经 SAF `CreateDocument("application/json")` 保存完整 `config.json`；「导入备份文件」经 `OpenDocument` 读取并校验后调用 `ArtworkCoordinator.importConfig()` 整体替换配置、同步本地开关状态并重启 Wallet；
- **OneShot 界面**：「设置 → 数据 → 单次写入（OneShot）」打开 `OneShotScreen`，选择一张已识别卡片，按其当前映射设计（缺省取第一个 `builtin_*`，旧版本原始 URL 摘要键的映射同样能找到）合成位图，由 `OneShotExporter` 经 `su` 原地覆写 `cache/image_manager_disk_cache/<sha256(url)>.0`；弹窗带「重新读取」，配置或识别记录读不到时显示失败说明与重试按钮，识别记录部分损坏时提示列表可能不完整：
  - 首次覆写前 `cp -p` 备份到 `/data/adb/walletcanvas/originals/`；
  - 通过 `base64 -d > 目标文件` 截断写入已有文件，保持 inode、owner、mode 与 SELinux 标签；
  - 提供 `restore(artUrl)` 从备份恢复原缓存。主路径不触碰缓存目录。

### 配置快照

「设置 → 数据 → 导出配置快照到时间线」把当前配置快照写入时间线事件，便于在应用内快速回看（完整迁移请使用文件级备份）；配置读不到时提示「读取配置失败，操作未执行」。

---

## 兼容性与降级设计

- **不硬编码混淆名**：Hook 位点来自运行时结构探测与 `config.json`；类或方法缺失只跳过该位点并记录原因，不影响其他位点，也不改变 Wallet 原行为；
- **自动探测可降级**：探测只依赖公开 API（`ClassLoader.getResources` / `/proc/self/maps` + 纯 Kotlin DEX 读取），任一环节失败都返回空列表，手动位点照常安装；`auto-hooks.json` 以探测算法版本 + `walletStamp`（APK 路径 / 修改时间 / 大小）失效，APK 不可读时回退逐条反射校验；
- **失败不抛给宿主**：安装流程与每个位点的安装均以 `runCatching` 包裹；`resolve()` 的每一层判断失败都返回 `null` 放行原 URL；参数无法安全适配时保留原参数；
- **异步安装**：Hook 安装在单线程守护 executor 中执行，`status.json` 先写 `loading` 再异步更新，不阻塞 Wallet 冷启动；
- **热路径不做重 I/O**：Hook 侧缓存配置快照（按文件 stamp 失效）、URL → 卡身份摘要 LRU 缓存与 PNG 校验缓存（按文件 stamp 失效），`seen` 观察合并冷却并异步写入、计数 flush 也投递到同一写入队列，周期性压缩 `seen.json`；App 侧所有 `su` 读写与图片合成在 `Dispatchers.IO` 执行，页面快照（config / status / seen）一次 `su` 批量读取（失败时回退逐文件读）；
- **确定性文件名**：App 合成与 Hook 查找使用同一哈希公式 `sha256("$designId:${updatedAt}")`，Hook 进程无需读取位图或设计参数；
- **原图不被破坏**：主路径不修改 Wallet 缓存；`OneShotExporter` 覆写前先备份原文件并恢复文件属性；
- **可回滚**：单卡还原、还原全部原图、位点删除都只改 `config.json` 并重启 Wallet；卸载模块后 Wallet 回到原始 URL 加载。

当前版本的已知边界：

- **自动探测依赖图片请求构建器形态**：结构筛选假设图片请求构建器同时保留 `(Object)` / `(String)` setter 与 `ImageView` 目标或 `Bitmap` / `Drawable` setter；Wallet 若大改加载链（换用其它图片库或去掉这些 setter）可能探测不到，此时可直接编辑 `config.json` 的 `hookSignatures` 兜底；
- **自动位点只替换已映射卡片**：`context = "auto"` 与 `observe` 都不参与 `autoSkinNewCards`；`Uri.parse` 观察位点与自动位点只记录卡面 URL 形态的地址或已映射 URL（`ArtworkKeys.isLikelyArtworkUrl`），普通链接、图标不会进入 `seen.json`，调用栈候选仅在内置 Glide / Coil 候选命中已映射 URL 时产生并只写入诊断数据；
- **上下文判定仍以启发式为主**：位点可显式指定 `context` 字段，未指定时按声明类名关键字推断，不保证覆盖所有版本；
- **原卡下载受 URL 可用性限制**：部分卡面 URL 依赖 Wallet 登录态或会过期，下载失败时自动回退为不保留原卡；圆角遮罩仅当原图本身带透明圆角时生效；
- **图片贴纸需自行导入**：自定义图片贴纸通过 SAF 导入，保存在 App 私有目录 `files/stickers/`，不随设计包迁移；内置 12 款矢量贴纸属于 `sticker` 图层，只存贴纸 id、不依赖文件，可随设计包与配方迁移；
- **充电 / 低电量依赖 sysfs**：电池目录先按 `type` 为 `Battery` 识别，再回退到常见名称；少数设备两个位置都读不到时规则不会触发，并每 10 分钟记录一次日志；
- **应用锁依赖设备凭证**：设备未设置 PIN / 图案 / 生物识别时应用锁自动跳过；防截屏只作用于本模块界面；
- **打码为块状马赛克**：固定块大小（区域短边 1/6，最小 8px），不支持高斯模糊或自定义图案；
- **设计包不含素材**：设计包与配方均只含参数，不含照片、原卡图；`originalPath` / `sourcePath` 指向本机私有目录，换机后需重新导入；
- **备份导入为整体替换**：不做逐项合并；
- **OneShot 依赖缓存文件已存在**：需先在 Wallet 浏览过该卡片使 Glide 生成缓存，且需要 root；
- **界面仅中文**：文案仍硬编码在 Composable 中，中英双语尚未抽取。

---

## 工程与质量

| 项 | 现状 |
|---|---|
| 单元测试 | 12 个 JVM 测试类共 **87 个用例**（`OriginalArt` 的原卡面下载依赖真实网络与 Android `BitmapFactory`，未纳入 JVM 单测）：`ArtworkKeysTest`（13，摘要 / 规范化 / 自动位点签名去重 / `artworkHash`）、`CardLibraryTest`（3）、`AutoHookSitesTest`（3，位点签名去重）、`BadgeRegionMathTest`（8，徽标框选几何）、`StickerCatalogTest`（2）、`ArtworkResponderTest`（17，槽位与回退、规范化键与旧原始键映射、accent 哈希、禁用 / 隐藏卡、全局模式、自动套肤范围、轮换与规则、单主题规则使用所选自定义设计、多条规则同时满足时靠前者优先、无 PNG / 非 http 放行、`observe` 记录范围、`auto` 位点只处理已映射或卡面图床地址）、`BridgeStoreTest`（20，配置与状态的序列化往返、界面快照批读与回退、配置读取失败与文件缺失的区分、界面快照对不可解析文件打标、空首启与后端不可达的区分、识别记录坏行判定、seen 压缩与 limit、探测缓存往返 / 负缓存 / 旧版本拒绝、PNG URI 缓存失效）、`DesignCleanupTest`（5，删除设计后清理卡片槽位 / 轮换 / 历史与规则）、`CardsMappingKeyTest`（3，规范化键优先、旧原始键回退与未映射卡回退）、`BatchApplyTest`（6，批量套用键去重、新卡写入、旧字段保留、历史截断、槽位变体与空键忽略）、`RulePlanTest`（4，规则原位替换与追加、上移 / 下移与端点保护、已有设计保留与默认回退、规则名称）、`BackupCatalogTest`（3，备份文件名时间戳解析、大小与时间标签）；JVM 单测启用 `returnDefaultValues` 并使用真实 `org.json` 依赖 |
| 静态检查 | CI 运行 `lintDebug`，当前 **0 error / 0 warning**（仅 `ActivityThread` 反射与 Wallet 私有目录绝对路径两处按设计所需，用定向 `@SuppressLint` 标注） |
| 体积 | R8 + `shrinkResources` + `-repackageclasses` 后 Release APK 约 **2.6 MB**（未签名；0.1.25 为 5.38 MB）。体积控制：`localeFilters` 只保留 `zh-rCN` / `en` 语言资源，`packaging` 压缩 dex 与原生库（`useLegacyPackaging`，安装时由系统解压一次，安装后占用略增）并排除第三方 LICENSE / NOTICE 文本；keep 规则只保留 `XposedMain`、`libxposed.**`、`hook.**` |
| 产物断言 | CI 在签名前校验 APK 含 `META-INF/xposed/{java_init.list,module.prop,scope.list}` 且 dex 中存在 `com/uuapi/walletcanvas/XposedMain`，防止 R8 裁剪导致「装上但没有任何 Hook」 |
| 版本号 | 根目录 [`VERSION`](VERSION) 为人工基准：CI 取最新 tag 的版本，`VERSION` 更新则直接使用，否则自动 patch +1；`versionCode` 取最新 tag 的 code + 1；通过 `-PwalletcanvasVersionCode` / `-PwalletcanvasVersionName` 传入 Gradle，本地构建回退 `1` / `dev-local`；release tag 为 `<versionCode>-<versionName>` |
| 签名 | CI 用 [`uuapi/apkautosign@v1`](https://github.com/uuapi/apkautosign)，密钥只存在于 runner 临时目录；`SIGNING_CERT_SHA256` 指纹不符直接失败 |
| 发布说明 | `generate_release_notes: true`，按 commit 自动生成；同时上传 `mapping.txt` 与 `SIGNING_INFO.txt` |
| 代码规模 | 主源码 27 个 Kotlin/Java 文件、约 6200 行，按 `core` / `hook` / `oneshot` / `ui` 分层 |

---

## 构建

| 依赖 | 版本 |
|---|---|
| JDK | 21（CI 与本仓库验证使用） |
| Android SDK | platform **37.2**（`platforms;android-37.2`）· build-tools **37.0.0** · minSdk 31 / targetSdk 36 |
| Gradle | 9.7.1（wrapper 自带） |
| AGP / Kotlin | 9.1.0 / 2.4.20（AGP 9 内置 Kotlin，另加 Compose compiler 插件） |
| Compose | BOM 2026.09.00 · Material3 1.5.0 · activity-compose 1.13.0 · lifecycle 2.10.0 |
| ApkUiKit | `com.github.uuapi:apkuikit` 0.12.1（JitPack） |
| libxposed | `api` 102.0.0（compileOnly）· `interface` / `service` 102.0.0 |

```bash
./gradlew assembleDebug                              # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease                            # 同签名 Release 包
./gradlew testDebugUnitTest lintDebug                # 本地跑一遍 CI 的检查
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease --offline --no-daemon
```

**签名**：本地构建时在项目根放一个 `keystore.properties`（已 gitignore）：

```properties
storeFile=C:/Users/<你的用户名>/.android-keys/personal.keystore
storePassword=…
keyAlias=personal
keyPassword=…
```

存在时 Debug / Release 均以该密钥签名；不存在时 Release 产物为 unsigned，由 CI 签名。

CI 通过 `uuapi/apkautosign@v1` 签名，密钥来自仓库 Secrets：

| Secret / 变量 | 内容 |
|---|---|
| `AUTOSIGN_KEYSTORE_BASE64` | keystore 的 Base64 |
| `AUTOSIGN_KEYSTORE_PASSWORD` | 密钥库密码 |
| `AUTOSIGN_KEY_ALIAS` | `personal` |
| `AUTOSIGN_KEY_PASSWORD` | 密钥密码 |
| `SIGNING_CERT_SHA256`（变量） | 产物指纹强制校验，不符即失败 |

证书：`CN=uuapi Personal Android Signing, O=uuapi`
SHA-256：`BC:92:25:AC:F2:31:79:C2:E5:A5:CA:96:79:83:CD:6D:59:57:A9:85:26:CC:C3:CD:19:56:46:81:EC:FD:B6:1C`

---

## 发布到 LSPosed 仓库

LSPosed 管理器的「仓库」页读的是 `modules.lsposed.org`，背后是**一个模块一个 GitHub 仓库**：`Xposed-Modules-Repo/<applicationId>`。本模块的 applicationId 是 `io.github.uuapi.walletcanvas`，对应仓库为 <https://github.com/Xposed-Modules-Repo/io.github.uuapi.walletcanvas>。

**版本规则**：

- 面向用户的版本号以仓库根目录 [`VERSION`](VERSION) 为基准（语义化版本，如 `0.1.0`）：`VERSION` 比最新 release 新时直接使用（手动升 minor / major 改这里），否则 CI 自动在最新 release 的 patch 上 +1；
- `versionCode` 取既有 release tag 中最大 `<code>-*` 的 code + 1；release tag 保持 LSPosed 要求的 `<versionCode>-<versionName>`（如 `1-0.1.0`），资产为同一份已签名 APK；
- 仅 `app/src/**`、`app/build.gradle`、`gradle.properties`、`VERSION` 等改动会触发构建；纯文档改动被 `paths-ignore` 跳过，需要发版时可手动 `workflow_dispatch`。

**上架步骤**：

1. 在 <https://modules.lsposed.org/submission> 提交 `[submission] io.github.uuapi.walletcanvas` 并接受维护者邀请，创建 `Xposed-Modules-Repo/io.github.uuapi.walletcanvas`；
2. 目标仓库需满足：description 非空（模块显示名）、有 `SUMMARY` 与 `README.md`、至少一个带 APK 的合规 tag release；
3. 在 `uuapi/fcmfix` 的 `mirror/modules.txt` 追加 `uuapi/WalletCanvas io.github.uuapi.walletcanvas`，并补充 `mirror/descriptions/io.github.uuapi.walletcanvas.txt`，由中心镜像流水线同步 Release 与描述。

> 当前账号对 `Xposed-Modules-Repo` 组织仅有 maintain 权限，无法自行建仓，需先完成第 1 步的提交。

---

## 卸载与还原

本模块不修改系统设置、不写开机脚本、不挂载任何分区，卸载后不留下系统级改动：

| 改动 | 卸载后怎么处理 |
|---|---|
| **卡面映射与全局模式**（`config.json`） | Hook 随模块卸载停止加载，Wallet 回到原始 URL 加载。建议卸载前先在「设置 → 数据 → 还原全部原图」清空映射 |
| **共享桥文件**（Wallet 私有目录 `files/walletcanvas/`） | 卸载后不再被读取；残留的 `config.json` / `seen.json` / `status.json` / `artworks/` 可随清除 Wallet 数据一起移除，或用 root 删除 |
| **Hook** | 随模块卸载停止加载，无需额外还原 |
| **系统设置 / 开机脚本 / hosts / 挂载** | 无：本模块不触碰这些位置 |

> 还原不必等到卸载：「卡片」页单卡「还原」与「设置 → 数据 → 还原全部原图」都只改 `config.json` 并重启 Wallet，随时可逆。

---

## 安装

1. 确认设备具备 **Root**、**LSPosed（libxposed API 102）** 与 Google Wallet（`com.google.android.apps.walletnfcrel`）；
2. 从 [Releases](https://github.com/uuapi/WalletCanvas/releases) 下载已签名 APK 并安装；
3. 在 LSPosed 中启用 WalletCanvas，作用域**只勾选 Google Wallet**，重启 Google Wallet；
4. 打开一次 Google Wallet 并浏览卡片列表，模块会按当前安装包的类结构自动探测并挂载卡面入口（结果写入 `status.json` 的 `autoSites` 与 `auto-hooks.json` 缓存，并记下该版本 APK 的 `walletStamp`；此后冷启动直接复用缓存，包括探测不到位点时的空结果，Wallet 更新后自动重扫）；
5. 回到 WalletCanvas「卡片」页确认出现已识别卡面，选择设计套用；界面不展示位点，若「状态」页一直停在「待处理」，按 [M0 探针指南](docs/M0-探针指南.md) 排查。

> 本模块使用独立签名 `CN=uuapi Personal Android Signing`。若设备上装过其他签名或包名的同族模块，请先卸载旧版；两个卡面模块同时启用可能对同一批卡面 URL 各做一次替换。

---

## 排障

先看「状态」页：结论卡会直接给出 `status.json` 的 `state` 与最近一次 `message`，2×2 指标与检查项逐项列出 Root、注入、卡面入口就绪状态与 Wallet 版本。命令行辅助：

```bash
# 模块与 Hook 日志
adb logcat -d | grep -E "WalletCanvas|walletcanvas"

# 注入状态（state / hookSites / message）
adb shell su -c 'cat /data/data/com.google.android.apps.walletnfcrel/files/walletcanvas/status.json'

# 最近捕获的卡面 URL
adb shell su -c 'tail -5 /data/data/com.google.android.apps.walletnfcrel/files/walletcanvas/seen.json'

# 已生成的卡面图片
adb shell su -c 'ls -l /data/data/com.google.android.apps.walletnfcrel/files/walletcanvas/artworks'
```

| 现象 | 大概率原因 | 怎么确认 / 处理 |
|---|---|---|
| 状态页结论卡显示「尚未收到 Hook 进程状态」 | 模块未启用、作用域未勾选、Wallet 未重启，或 Wallet 尚未启动过 | 检查 LSPosed 作用域与启用状态，强行停止 Google Wallet 后重新打开，再点「重新检测」 |
| 状态页显示「当前 Wallet 版本暂未适配，请重新打开 Wallet 再试」 | 自动探测未命中且 `hookSignatures` 为空，或手动类名 / 方法名 / 参数类型与当前版本不一致 | 看 logcat 中 `WalletCanvas` 的 `auto probe:` 行与 `status.json` 的 `message` / `autoSites`；按 [M0 探针指南](docs/M0-探针指南.md) 排查，必要时编辑 `hookSignatures` |
| 自动探测不到任何位点 | Wallet 版本的图片请求构建器不符合结构特征，或 APK 内 dex 无法读取 | 看 logcat 的 `auto probe:` 行：`apks=0` 表示没找到 APK 路径，`strict=0 relaxed=0` 表示结构未命中；按 [M0 探针指南](docs/M0-探针指南.md) 定位后写入 `config.json` 的 `hookSignatures` 兜底。若安装新版后仍看到旧的 `reusing N cached site(s)`、没有 `scanning Wallet build`，说明 `auto-hooks.json` 仍是旧格式或 `walletStamp` 未变：可删除该缓存文件后重开 Wallet 强制重扫 |
| 检查项「卡面入口」显示已就绪，但「卡片」页没有 URL | 位点命中了方法，但不是实际加载卡面 URL 的调用点 | 看 logcat 的 `site hooked` 与 `seen.json`，找更靠近图片加载库调用的入口后写入 `hookSignatures` |
| 「卡片」页有 URL，套用后卡面不变 | 映射未写入、图片未生成，或 Wallet 未重启 | 检查 `config.json` 的 `cards` 与 `artworks/` 下对应 PNG；确认 root 可用后重新套用一次 |
| 保存设计 / 套用提示写入失败 | 无 root，或 `su` 被拒绝 | 状态页「ROOT」指标应为「可用」；检查 Magisk / KernelSU 授权 |
| Wallet 更新后失效 | 新版本混淆名变化 | 重启 Wallet 后 `walletStamp`（APK 路径 / 修改时间 / 大小）变化会自动重新扫描 dex（日志 `auto probe: Wallet build changed, rescanning`）；仍无效时按 [M0 探针指南](docs/M0-探针指南.md) 更新 `hookSignatures`，无需重装模块 |
| 隐私素卡没有覆盖全部卡片 | `artworks/__privacy.png` 尚未生成或写入失败 | 切换一次「隐私素卡模式」触发重新生成，再检查 `artworks/` 目录 |
| 状态页一直显示 `loading` | 注入线程异常或 Wallet 在安装期间被杀 | 重启 Wallet 再看 `status.json`；若仍为 `loading`，检查 logcat 中 `WalletCanvas` 标签 |

---

## 与参考项目对比

| | [gwallet-cardart](https://github.com/andyching168/gwallet-cardart) | [ZetaCard](https://github.com/hxfuxyy/ZetaCard) | **WalletCanvas** |
|---|---|---|---|
| 工作层 | Glide 磁盘缓存覆写（`inotifyd` + journal） | 渲染层 Hook | **URL 加载入口 Hook** |
| Root | 必需（常驻 / 临时） | 不需要 | App 侧需要（写桥文件、重启 Wallet）；Hook 进程本身不需要 |
| 卡面来源 | 预写缓存文件 | 渲染替换 | `https://…` → `file://…/artworks/<hash>.png` |
| 位点适配 | 固定缓存路径 | 自适应发现 | **默认自动探测（DEX 结构筛选，兼容 R8 混淆）+ 手动位点兜底** |
| 内置设计 | — | 6 套 + 照片编辑器 | **10 套自有模板 + 在线素材库（Cardentify / CardArt）+ 照片导入 + 亮度/阴影/卡名/色标 + 实时预览** |
| 列表 / 刷卡双卡面 | — | — | **✓（列表 / 刷卡 / 两者槽位 + 位点 `context`）** |
| 新卡自动换肤 | — | — | **✓（Hook 侧内置设计回退）** |
| 一键隐私素卡 | — | — | **✓（应用内 + 快捷设置磁贴）** |
| 深色自动换肤 | — | — | **✓（Hook 侧夜间模式规则）** |
| 相似卡防混淆 | — | — | **✓（按卡片派生色标）** |
| 自愈巡检 | — | — | **✓（打开应用时 + 手动触发）** |
| Wallet 更新告警 | — | — | **✓（版本变化且卡面入口未就绪时提示）** |
| 智能位点推荐 | — | 自适应发现 | **✓（内置 Glide / Coil 自动位点调用栈反推，仅内部诊断）** |
| 原卡保留换肤 | 保留圆角 / 透明区 | — | **✓（下载原图：圆角遮罩 + 徽标保留，支持在原卡上手动框选徽标区域）** |
| 多图层 / 主色 / 定时轮换 | — | 照片编辑器 | **✓（文字 / 色块 / 圆点 / 贴纸图层、照片主色叠加、深色 / 定时 / 每日轮换）** |
| 文件级备份 / OneShot | — | ZIP 备份 | **✓（JSON 文件导入导出、OneShot 界面）** |
| 模板与图案 | — | 6 套 | **10 套（弥散 / 棱镜 / 碳纤 / 颗粒 / 条纹 / 圆点 / 网格 / 波浪 / 斜切 / 自定义双色渐变）** |
| 图层样式与打码 | — | — | **✓（粗体 / 阴影 / 对齐、上移 / 下移 / 复制、自定义颜色、预览图拖动、局部马赛克）** |
| 版本回退 / 标签 / 自动备份 | — | — | **✓（最近 5 版回退、卡片标签、本地自动备份 10 份）** |
| 快捷方式 / 小组件 / 深链 | — | — | **✓（长按快捷方式、桌面小组件、`walletcanvas://recipe`）** |
| 单卡隐藏 / 每卡轮换 | — | — | **✓（`CardDesign.hidden`、`rotateDesignIds` 按日轮换）** |
| 充电 / 低电量规则 | — | — | **✓（sysfs 电池状态，无需权限）** |
| 照片编辑 / 撤销重做 / 字体 / 光泽描边 | — | 照片编辑器 | **✓（旋转翻转裁剪、20 步撤销、4 字体、光泽与描边）** |
| 设计管理 / 设计包 / 替换趋势 | — | — | **✓（缩略图、搜索、引用统计、重命名删除、设计包导入导出、Canvas 折线图）** |
| 图片贴纸 / 图层旋转 | — | — | **✓（SAF 导入贴纸 + 12 款内置矢量贴纸，全部图层支持 0–360° 旋转）** |
| 模板数量 | — | 6 套 | **10 套自有模板，另可在线检索 Cardentify / CardArt 卡面** |
| 应用锁 / 防截屏 | — | — | **✓（设备凭证验证、FLAG_SECURE）** |
| 隐私素卡自定义颜色 | — | — | **✓（5 个预设色，重新生成隐私卡面）** |
| 首次引导 / 一键修复 | — | — | **✓（三步引导、巡检 + 清空 URL + 重启）** |
| 备份 | — | ZIP | 时间线快照（文件导出在 M1） |
| 界面 | 临时 root 单次版 App | 应用内界面 | **ApkUiKit 0.12.1 四页签（默认 COUI）** |
| 框架 API | — | LSPosed | **libxposed API 102** |
| 许可 | MIT | — | GPL-3.0 |

---

## 路线图

- [x] **M0（0.1.0）**：libxposed API 102 模块骨架、配置驱动 Hook、四文件桥、唯一决策点与写入口、图像合成骨架、6 套内置设计、隐私素卡、四页签 UI、M0 位点编辑器、CI 自动发版
- [x] **0.1.1**：写入通道改为 stdin 管道（修复大图 argv 超限与 PNG 被写成 Base64 文本）、UI 读写全部移出主线程、Hook 热路径配置缓存与 `seen` 去重压缩、规范化 URL 卡身份、新卡自动套肤、Glide / Coil 自动位点实验开关、`adaptArg` 安全放行
- [x] **0.1.2**：设计编辑器（照片导入 / 亮度 / 阴影 / 卡名 / 实时预览 / 设计配方）、列表与刷卡双槽位与位点 `context`、深色自动换肤、相似卡防混淆色标、快捷设置磁贴、自愈巡检、Wallet 更新告警、位点命中统计
- [x] **0.1.3**：智能位点推荐（自动位点调用栈反推）、原卡保留换肤（下载原图 + 圆角遮罩 + 徽标保留）、多图层（文字 / 色块 / 圆点）、照片主色叠加、定时与每日轮换规则、卡片搜索筛选、诊断报告分享、文件级备份导入导出、OneShot 界面入口
- [x] **0.1.4**：模板库扩到 13 套并支持自定义双色渐变、文字样式（粗体 / 阴影 / 对齐）、原图对比预览、局部打码、周末定时与多窗口规则、版本历史回退、卡片标签、批量套用选模板、自动本地备份、App 快捷方式、桌面小组件、深链分享配方、状态页重启 Wallet / 清空已识别 URL
- [x] **0.1.5**：单卡隐藏、每卡多设计轮换、充电中 / 低电量规则、卡类型识别与推荐模板、照片旋转翻转与居中裁剪、编辑器 20 步撤销重做、文字字体、光泽与描边、主色一键渐变、设计管理页与设计包导入导出、模板收藏与最近使用、命中趋势折线图
- [x] **0.1.6**：图片贴纸图层与全部图层旋转、徽标保留比例滑块、碳纤 / 颗粒 / 棱镜三套新模板、应用锁与防截屏、隐私素卡自定义颜色、首次引导、状态页一键修复与复制诊断报告、卡片标签筛选
- [x] **0.1.10**：移除 ZetaCard 风格的 6 套内置素材（保留 10 套自有程序化模板）；新增在线卡面素材库（Cardentify 全量索引 + CardArt 搜索，单张按需下载并导入设计编辑器）
- [x] **0.1.12**：ApkUiKit UI 重构；`Uri` 模型参数替换与 Google 图片尺寸后缀规范化；Wallet 26.46 实测位点
- [x] **0.1.13**：自动探测卡面入口（解析 `classes*.dex` 结构定位图片请求构建器，默认开启、带版本缓存与反射校验），App 位点页只读展示自动探测结果，手动位点降级为兜底
- [x] **0.1.14**：界面不再展示 Hook 位点（移除位点编辑器、「推荐位点」卡片及状态页 / 卡片页 / 设置页 / 小组件中的类名与位点数文案，删除 `ACTION_OPEN_HOOK` 快捷方式），自动适配开关移入「自动化」；修复探测缓存部分失效时不重扫、候选上限在反射确认前被占满的问题
- [x] **0.1.15**：Hook 热路径减负（URL → 卡身份摘要 LRU 缓存、PNG 校验按文件 stamp 缓存、计数 flush 异步落盘、特殊图路径统一走 `BridgeStore.artworkUri`）；修复 `observe` 位点触发自动套肤；探测缓存升级 v3（`walletStamp` 命中即复用，含空列表负缓存）；「已识别卡面」按 `sha256` 去重；界面快照单次 `su` 批读并失败回退；新增 24 个单测（共 45 个）；清理未用代码 / 资源与 KTX 迁移，`lintDebug` 归零
- [x] **0.1.16**：未套用卡面时在「卡片」列表与「选择卡面」面板显示原卡面缩略图（`OriginalArt`：从原卡面 URL 下载、规范化 URL 键磁盘缓存、进程内 LRU、失败回退占位图，不影响换肤 / 还原）
- [x] **0.1.21**：原卡徽标区域手动框选（编辑器在原卡面上拖拽 / 缩放框选保留区域，`DesignSpec.badgeRegion` 持久化并在合成时原位叠回；新增 10 个单测，共 55 个）
- [x] **0.1.22**：贴纸内置素材库（12 款程序化矢量贴纸，`StickerCatalog` 按路径绘制，编辑器「内置贴纸」面板点选即加为 `sticker` 图层，只存贴纸 id、不依赖文件，可随设计包与配方迁移；新增 2 个单测，共 57 个；路线图 M1 全部完成）
- [x] **0.1.23**：内置贴纸就地换款（选中贴纸图层后在面板内横向换款，当前贴纸高亮，换款保留位置 / 缩放 / 旋转 / 不透明度并记一步撤销；瓦片按下回弹与选中高亮遵循减弱动效设置）
- [x] **0.1.24**：编辑器撤销补齐（删除图层 / 打码区域、图层颜色 / 粗体 / 阴影 / 对齐 / 字体切换、打码区域增删均可撤销；图层与打码的全部滑杆改用带起止回调的滑块，一次拖动只记一步撤销，重复点当前选项不产生多余记录）
- [x] **0.1.25**：全局体验修补（设计管理弹窗在重命名 / 删除 / 导入后立即刷新设计列表；删除设计、清空本地时间线、清空已识别记录统一先弹确认并说明影响范围；`rememberLoaded` 刷新时保留旧数据，状态页与设置页刷新不再闪现「正在读取…」占位）
- [x] **0.1.26**：安装包瘦身（Release APK 5.38 MB → 约 2.7 MB：语言资源只保留简体中文与英文、dex 与原生库压缩存放、排除第三方许可证文本、R8 将重命名的类归入同一包；移除未直接使用的 lifecycle 显式依赖；57 个单测与 lint 保持通过）
- [x] **0.1.27**：编辑器与流畅度打磨（未保存退出先确认；显示卡名、色彩质感开关、描边颜色、导入照片、改回模板等补进撤销栈；合成器对本地照片与图片贴纸按目标尺寸降采样并及时回收临时位图；卡片筛选无结果时新增「清除筛选条件」按钮）
- [x] **0.1.28**：编辑器与列表筛选补齐（图层列表按叠放顺序显示最上层在前，选中图层可上移 / 下移 / 复制并撤销；图层颜色新增「自定义」色盘，一次调色记一步撤销；选中图层后可在预览图上直接拖动；设计管理新增按名称 / 模板 / id 搜索与无结果清零；卡片页新增按卡类型筛选并接入「清除筛选条件」）
- [x] **0.1.29**：健壮性修复（配置文件存在但读不到 / 解析失败时所有写操作拒绝执行并提示，不再用空配置覆盖已有数据；读取失败不再被 Hook 缓存成空配置；`auto` / `observe` 位点只对已映射或卡面图床地址生效，图标与插画不再被全局模式或场景规则替换；卡片页与状态页在读不到配置时给出明确提示并保留旧数据；状态读取失败不写入趋势采样；编辑器提取主色先降采样、原卡面下载经临时文件原子落盘并带下载序号守卫与复用、开关计入撤销；卡名与渐变两个色盘计入撤销、拖动时延后重合成；粘贴配方完整重置编辑器状态；新增 4 个单测，共 61 个）
- [x] **0.1.30**：健壮性与细节修复（回归修复：界面快照区分空首启与后端不可达，识别记录坏行不再被当作空记录；删除设计同时清理槽位 / 轮换 / 历史与相关规则，删除自动套肤内置设计时关闭该开关；自动备份扩展到回退 / 还原 / 删除设计 / 场景规则 / 导入并如实提示失败；卡片页与 OneShot 兼容旧版本按原始 URL 摘要保存的映射；设置页、状态页、设计管理、OneShot、桌面小组件与快捷设置磁贴在读取失败时给出明确提示并禁用不安全操作；检查 / 替换次数跨 Wallet 重启累计；电池目录按类型识别并回退常见路径；新增 11 个单测，共 72 个）
- [x] **0.1.31**：批量套用改为单次写入（新增 `ArtworkCoordinator.applyBatch()` 与纯函数 `mergeBatchCards()`：N 张卡只发布一次图片、写一次配置、备份一次、重启一次 Wallet、记一条汇总事件，不再把旧自动备份挤出保留窗口；新增 6 个单测，共 78 个）
- [x] **0.1.32**：场景规则可选任意已保存 / 自定义设计并支持优先级排序（设置页「规则优先级与设计」）；App 内「自动备份」面板可浏览并一键恢复最近备份（先确认再整体替换配置）；新增 9 个单测，共 87 个
- [ ] **M2**：中英双语界面（文案抽取到 `strings.xml` + `values-en`）
- [ ] **M3**：差异化能力（F1–F9 / U1–U6）：品牌基因保留换肤增强、场景化自动换肤扩展、相似卡防混淆增强

详细规划与效果级去重决策表见 [`docs/实现文档.md`](docs/实现文档.md)。

---

## 参考引用

1. **andyching168/gwallet-cardart**（MIT）— Glide 磁盘缓存覆写、`sha256(artUrl)` 缓存键、一次性导出与原卡圆角 / 透明区保留思路。<https://github.com/andyching168/gwallet-cardart>
2. **hxfuxyy/ZetaCard** — LSPosed 渲染层 Hook、自适应位点发现、6 套内置设计与照片编辑器的用户可见效果参考。<https://github.com/hxfuxyy/ZetaCard>
3. **libxposed 现代 API** — 模块基于 `io.github.libxposed:api` 102。<https://github.com/libxposed/api> · <https://github.com/libxposed/service>
4. **LSPosed** — 运行容器与模块管理。<https://github.com/LSPosed/LSPosed>
5. **uuapi/ApkUiKit**（GPL-3.0）— COUI / MIUIX / Mochi / Material 四皮肤与界面组件。<https://github.com/uuapi/apkuikit>
6. **uuapi/apkautosign**（MIT）— CI 自动签名与证书指纹校验。<https://github.com/uuapi/apkautosign>
7. **uuapi/fcmfix** — 四页签信息架构、`VERSION` + tag 发版规则与 libxposed API 102 工程范式。<https://github.com/uuapi/fcmfix>

---

## 致谢与许可

- [andyching168](https://github.com/andyching168) 的 `gwallet-cardart` 与 [hxfuxyy](https://github.com/hxfuxyy) 的 `ZetaCard` 是本项目的功能并集来源与主要设计参考，深表感谢；
- 界面基于 [uuapi/ApkUiKit](https://github.com/uuapi/apkuikit)，本项目因此以 **[GPL-3.0](LICENSE)** 分发，第三方组件见 [NOTICE](NOTICE)；
- Google Wallet 是 Google LLC 的商标，本项目与 Google 无关联、未获其认可或赞助；
- 分支维护：[uuapi/WalletCanvas](https://github.com/uuapi/WalletCanvas)。
