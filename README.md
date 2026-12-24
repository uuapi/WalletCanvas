# WalletCanvas

[![Android CI](https://github.com/uuapi/WalletCanvas/actions/workflows/android.yml/badge.svg)](https://github.com/uuapi/WalletCanvas/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/uuapi/WalletCanvas?label=release)](https://github.com/uuapi/WalletCanvas/releases)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE)
[![Android](https://img.shields.io/badge/Android-12%2B%20(API%2031)-3ddc84?logo=android&logoColor=white)](#系统要求)
[![libxposed](https://img.shields.io/badge/libxposed-API%20102-6f42c1)](https://github.com/libxposed/api)
[![Scope](https://img.shields.io/badge/scope-Google%20Wallet-4285f4?logo=google&logoColor=white)](#系统要求)

> **为 Google Wallet 提供可编程卡面替换的 LSPosed 模块。**
> 以「效果级去重」为设计原则，统一 `gwallet-cardart` 与 `ZetaCard` 的用户可见能力，并通过单一替换决策点、单图像合成管线和四文件跨进程桥实现可维护、可诊断、可随版本适配的卡面自定义。

- **包名**：`io.github.uuapi.walletcanvas`
- **模块入口**：libxposed API 102（`com.uuapi.walletcanvas.XposedMain`）
- **作用域**：仅 `com.google.android.apps.walletnfcrel`
- **界面**：Jetpack Compose + [ApkUiKit](https://github.com/uuapi/apkuikit)（默认 COUI，可切换四套皮肤）
- **许可**：GPL-3.0

---

## 目录

- [概述](#概述)
- [核心特性](#核心特性)
- [系统要求](#系统要求)
- [快速开始](#快速开始)
- [配置卡面入口（M0）](#配置卡面入口m0)
- [架构设计](#架构设计)
- [构建与开发](#构建与开发)
- [持续集成与签名](#持续集成与签名)
- [版本与发布](#版本与发布)
- [已知限制与排错](#已知限制与排错)
- [路线图](#路线图)
- [贡献](#贡献)
- [致谢与许可](#致谢与许可)

---

## 概述

Google Wallet 的支付卡卡面由远端图片 URL 下发，应用在运行时通过图片加载库拉取并缓存。围绕这一机制，社区已出现两类实现：

| 路线 | 代表项目 | 实现方式 | 主要局限 |
|---|---|---|---|
| 缓存覆写 | `gwallet-cardart` | 直接替换 Glide 磁盘缓存文件 | 依赖 root 与固定缓存路径，无法感知卡片语义 |
| 渲染 Hook | `ZetaCard` | Hook 卡面渲染层替换图片 | 受混淆与版本更新影响，需处理位点发现 |

WalletCanvas 不再叠加第三套机制，而是把两者**最终呈现给用户的效果**取并集，再在实现层去重：

1. **唯一决策点**：`ArtworkResponder.resolve(artUrl)` 是全项目唯一决定「该 URL 返回什么图片」的函数；
2. **唯一写入口**：`ArtworkCoordinator` 负责编译设计、发布图片、更新映射与重启 Wallet；
3. **唯一图像管线**：`ArtworkComposer` 以 `DesignSpec` 纯函数重合成，重复编辑不会叠加旧图层；
4. **不重复造轮子**：不常驻覆写 Glide 缓存、不使用 `inotifyd`、不合成 Glide journal、不维护第二套 WebUI；仅在 OneShot 兼容出口保留一次显式缓存写入。

---

## 核心特性

### 卡面替换

- **URL 入口替换**：在主路径 Hook 卡面图片 URL 加载入口，将远端 URL 替换为模块生成的本地 `file://` 资源，渲染链路无需改动。
- **6 套内置设计**：`violet`、`midnight`、`aurora`、`ocean`、`holo`、`pearl`，由 `DesignSpec` 驱动，可随时重新编辑并重新合成。
- **高质量图像管线**：Lanczos3 重采样、sRGB 线性光空间缩放、2× 高清输出，并保留原卡 alpha mask，使圆角与透明区域与原生卡面一致。
- **一键隐私素卡**：全局切换为无徽标、无卡名的统一素卡，再次切换即可恢复原图，适合展示与录屏场景。
- **批量套用与单卡还原**：对已识别的卡片批量应用设计，或逐张恢复 Wallet 原始卡面。
- **OneShot 兼容出口**：面向临时 root 的单次导出场景，原地覆写 Glide 缓存文件并保持 inode、uid/gid、mode 与 SELinux 标签不变；这是全项目唯一显式写缓存的位置。

### 管理与诊断

- **四页签控制台**：`状态 / 卡片 / 时间线 / 设置`，信息架构与 [fcmfix](https://github.com/uuapi/fcmfix) 保持一致。
- **四套界面皮肤**：COUI（默认）、MIUIX、Mochi、Material，可实时切换主题色、调色板与磨砂底栏。
- **Hook 位点编辑器**：不硬编码混淆类名与方法名，按当前 Wallet 版本配置并持久化位点，Wallet 更新时只需更新位点。
- **四文件跨进程桥**：`config.json`、`seen.json`、`status.json`、`artworks/<hash>.png` 位于 Wallet 私有目录，职责单一、易于排查。
- **状态早写与时间线**：注入初期即写入 `status.json`；换肤、还原、备份与状态事件统一进入本地时间线，诊断报告可一键落盘。

### 面向演进的架构预留

`DesignSpec` 图层与参数分离、`CardIdentityResolver` URL 归一与别名解析、`HookSignatureSpec` 的 `list` / `tap` 上下文区分，为后续差异化能力（列表/刷卡双卡面、品牌基因保留换肤、新卡自动换肤、相似卡防混淆等）预留了扩展点。完整设计见 [`docs/实现文档.md`](docs/实现文档.md)。

---

## 系统要求

| 项目 | 要求 |
|---|---|
| 系统 | Android 12 及以上（API 31+） |
| 框架 | LSPosed / 支持 libxposed API 102 的框架 |
| Root | Magisk / KernelSU（用于读写 Wallet 私有目录并重启 Wallet） |
| 目标应用 | Google Wallet（`com.google.android.apps.walletnfcrel`） |
| 构建环境 | JDK 21、Android SDK Platform 37.2、Build-Tools 37.0.0 |

---

## 快速开始

1. **下载安装**：从 [Releases](https://github.com/uuapi/WalletCanvas/releases) 获取已签名 APK 并安装。
2. **启用模块**：在 LSPosed 管理器中启用 WalletCanvas，作用域仅勾选 **Google Wallet**，随后重启 Google Wallet。
3. **配置位点**：打开 WalletCanvas →「状态」→「配置 Hook 位点」，按 [M0 探针指南](docs/M0-探针指南.md) 填写当前 Wallet 版本的卡面 URL 入口并保存。
4. **识别卡片**：打开一次 Google Wallet 并浏览卡片列表，模块会将识别到的卡面 URL 写入 `seen.json`。
5. **应用卡面**：回到 WalletCanvas →「卡片」页，选择目标卡片与内置设计，保存后模块会重启 Wallet 使替换生效。

> 位点配置会写入 `config.json` 并持久化；后续 Wallet 升级若入口发生变化，仅需在「配置 Hook 位点」中更新，无需重装模块。

---

## 配置卡面入口（M0）

Google Wallet 的卡面加载类与方法经过混淆且随版本变化，因此模块**不内置固定类名**，而是采用配置驱动的 Hook 安装方式：

- 在「状态 → 配置 Hook 位点」中新增位点，需提供：完整类名、方法名、参数类型列表、URL 参数下标、替换方式（`arg` 替换入参 / `result` 替换返回值）；
- 位点保存后写入 `config.json` 的 `hookSignatures` 字段，模块在下次注入时按位点安装 Hook；
- 状态页会显示已挂载位点数量与最近一次注入结果，便于确认是否生效。

完整的反编译定位流程、常见入口特征与排错表见 [`docs/M0-探针指南.md`](docs/M0-探针指南.md)。

---

## 架构设计

```text
┌──────────────────────────────┐        ┌──────────────────────────────────────┐
│  WalletCanvas App (RootFs)   │        │  Google Wallet 进程 (LocalFs)        │
│                              │        │                                      │
│  ApkUiKit 四页签 UI          │        │  XposedMain                          │
│         │                    │        │      │                               │
│         ▼                    │        │      ▼                               │
│  ArtworkCoordinator ─────────┼──► config.json ───► ArtworkResponder.resolve()│
│         │                    │        │                  │                   │
│         ▼                    │◄── seen.json ────────────┤                   │
│  ArtworkComposer             │◄── status.json ──────────┤                   │
│         │                    │        │                  ▼                   │
│         ▼                    │        │           卡面 URL → file:// 替换    │
│  artworks/<hash>.png ────────┼────────┼──► Wallet 图片加载与渲染             │
└──────────────────────────────┘        └──────────────────────────────────────┘
```

### 跨进程桥协议

| 文件 | 写入方 | 读取方 | 用途 |
|---|---|---|---|
| `config.json` | App | Hook | 全局模式、卡片映射、设计定义、Hook 位点 |
| `seen.json` | Hook | App | Hook 捕获到的卡面 URL 与上下文 |
| `status.json` | Hook | App | 注入状态、已挂载位点、失败原因 |
| `artworks/<hash>.png` | App | Hook / Wallet | 合成后的卡面图片 |

所有文件位于 `/data/data/com.google.android.apps.walletnfcrel/files/walletcanvas/`，由 `BridgeStore` 统一序列化与读写。

### 模块职责

| 层 | 组件 | 职责 |
|---|---|---|
| 入口 | `XposedMain` | libxposed API 102 入口，校验包名后安装 Hook |
| Hook | `WalletArtHook` | 读取位点配置、安装方法 Hook、维护 `status.json` |
| 决策 | `ArtworkResponder` | 唯一替换决策：解析 URL、记录 `seen.json`、返回本地资源 URI |
| 发现 | `ArtworkKeys` / `CardIdentityResolver` | URL 规范化、SHA-256 标识、卡片别名解析 |
| 状态 | `BridgeStore` / `StateStore` | 跨进程文件桥与本地偏好、时间线 |
| 合成 | `ArtworkComposer` | 图层合成、Lanczos3 重采样、原卡遮罩保留 |
| 协调 | `ArtworkCoordinator` | 唯一写入口：编译、发布、更新映射、重启 Wallet |
| 兼容 | `OneShotExporter` | 临时 root 单次导出，原地覆写 Glide 缓存 |
| 界面 | `ui/*` | 四页签控制台、外观面板、位点编辑器 |

---

## 构建与开发

```bash
# 单元测试 + Lint + Debug/Release 构建
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease --offline --no-daemon
```

| 工具链 | 版本 |
|---|---|
| JDK | 21 |
| Gradle | 9.7.1 |
| Android Gradle Plugin | 9.1.0 |
| Kotlin | 2.4.20 |
| compileSdk / targetSdk / minSdk | 37.2 / 36 / 31 |
| Compose BOM | 2026.09.00 |
| ApkUiKit | 0.12.1 |

本地构建默认使用调试签名；如根目录存在 `keystore.properties`，Debug 与 Release 均会使用其中配置的签名。CI 签名由 [`uuapi/apkautosign@v1`](https://github.com/uuapi/apkautosign) 完成，并通过 `expected-cert-sha256` 强校验证书指纹。

---

## 持续集成与签名

工作流定义于 [`.github/workflows/android.yml`](.github/workflows/android.yml)，流程如下：

1. 安装 JDK 21 与 Android SDK 37.2 / Build-Tools 37.0.0；
2. 依据 `VERSION` 与历史 tag 计算 `versionCode` / `versionName`；
3. 运行单元测试与 Lint；
4. 构建 Release APK；
5. **入口断言**：校验 APK 保留 `META-INF/xposed/{java_init.list,module.prop,scope.list}`，且 dex 中存在 `com/uuapi/walletcanvas/XposedMain`，防止 R8 裁剪导致「安装后无任何 Hook」；
6. 使用个人 keystore 签名并核对证书指纹；
7. 发布 GitHub Release 并上传签名 APK、`mapping.txt` 与签名信息。

### 仓库配置

| 类型 | 名称 | 说明 |
|---|---|---|
| Secret | `AUTOSIGN_KEYSTORE_BASE64` | 签名 keystore 的 Base64 内容 |
| Secret | `AUTOSIGN_KEYSTORE_PASSWORD` | keystore 密码 |
| Secret | `AUTOSIGN_KEY_ALIAS` | 签名别名 |
| Secret | `AUTOSIGN_KEY_PASSWORD` | key 密码 |
| Variable | `SIGNING_CERT_SHA256` | 期望的签名证书 SHA-256，用于校验 Secrets 是否正确 |

---

## 版本与发布

- 版本号单一来源为仓库根目录的 [`VERSION`](VERSION)（语义化版本）。
- Release tag 采用 `<versionCode>-<versionName>` 格式（例如 `1-0.1.0`），符合 LSPosed 模块仓库的抓取规范。
- 变更记录见 [`CHANGELOG.md`](CHANGELOG.md)。

---

## 已知限制与排错

| 现象 | 原因 | 处理方式 |
|---|---|---|
| 状态页显示「未挂载」 | 未配置 Hook 位点，或位点与当前 Wallet 版本不匹配 | 按 [M0 探针指南](docs/M0-探针指南.md) 重新定位并保存位点 |
| 状态页显示「未收到进程状态」 | 模块未启用、作用域未勾选或 Wallet 未重启 | 检查 LSPosed 作用域并强行停止 Google Wallet 后重新打开 |
| 「卡片」页为空 | 尚未在 Wallet 中浏览卡片，或 Hook 未生效 | 打开 Wallet 浏览卡片列表，回到状态页确认已挂载位点数量 |
| 套用后卡面未变化 | Wallet 图片缓存未失效 | 在卡片页重新保存以触发重启 Wallet，或清除 Wallet 缓存后重试 |
| 保存设计提示写入失败 | 未授予 root 或 Wallet 目录不可写 | 确认 Root 可用，并检查 `/data/data/com.google.android.apps.walletnfcrel/files/walletcanvas/` 权限 |

---

## 路线图

- [x] **M0**：libxposed API 102 模块骨架、配置驱动 Hook、四文件桥、四页签 UI、CI 自动发版
- [ ] **M1**：稳定反射 + 结构定位的自动位点发现，减少手动配置
- [ ] **M2**：照片编辑器与卡名叠加，完善 `DesignSpec` 图层体系
- [ ] **M3**：差异化能力（F1–F9 / U1–U6）：列表与刷卡双卡面、品牌基因保留换肤、新卡自动换肤、场景化自动换肤等

详细规划与优先级见 [`docs/实现文档.md`](docs/实现文档.md)。

---

## 贡献

欢迎提交 Issue 与 Pull Request：

- 提交缺陷前请先阅读 [M0 探针指南](docs/M0-探针指南.md)，并在 Issue 中附上模块版本、Wallet 版本、Android 版本与状态页诊断信息；
- 代码需通过 `./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease`；
- 新增 Hook 逻辑应保持「配置驱动、不硬编码混淆名」的原则，并同步更新文档。

---

## 致谢与许可

- [`andyching168/gwallet-cardart`](https://github.com/andyching168/gwallet-cardart)（MIT）：Glide 缓存覆写与一次性导出思路、原卡圆角与透明区保留方案。
- [`hxfuxyy/ZetaCard`](https://github.com/hxfuxyy/ZetaCard)：LSPosed 渲染层 Hook 思路与 6 套内置设计的用户可见效果参考。
- [`uuapi/ApkUiKit`](https://github.com/uuapi/apkuikit)（GPL-3.0）：四皮肤主题与界面组件。
- [`uuapi/apkautosign`](https://github.com/uuapi/apkautosign)（MIT）：CI 自动签名。
- [`uuapi/fcmfix`](https://github.com/uuapi/fcmfix)：四页签信息架构与 libxposed API 102 工程范式。

本项目采用 **GPL-3.0** 许可（因链接 GPL-3.0 的 ApkUiKit），详见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)。

### 提交到 LSPosed 模块仓库

CI 发布的 tag 遵循 `<versionCode>-<versionName>` 规范，满足 LSPosed 仓库抓取要求：

1. 在 <https://modules.lsposed.org/submission> 提交 `[submission] io.github.uuapi.walletcanvas`，并接受维护者邀请以创建 `Xposed-Modules-Repo/io.github.uuapi.walletcanvas`；
2. 在 `uuapi/fcmfix` 的 `mirror/modules.txt` 中追加 `uuapi/WalletCanvas io.github.uuapi.walletcanvas`，并补充 `mirror/descriptions/io.github.uuapi.walletcanvas.txt`，由中心镜像流水线自动同步 Release 与描述。
