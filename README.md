# WalletCanvas

[![Android CI](https://github.com/uuapi/WalletCanvas/actions/workflows/android.yml/badge.svg)](https://github.com/uuapi/WalletCanvas/actions/workflows/android.yml)

Google Wallet 卡面自定义 LSPosed 模块 —— 按**效果级去重**融合 `gwallet-cardart` 与 `ZetaCard` 的全部用户可见能力，并以 ApkUiKit 的 COUI 皮肤提供四页签管理界面。

> 包名：`io.github.uuapi.walletcanvas` · 框架：libxposed API 102 · 作用域：仅 `com.google.android.apps.walletnfcrel` · 许可：GPL-3.0

---

## 特性

**卡面能力（两项目效果并集，去重后只实现一次）**
- **统一替换决策**：全项目唯一 `ArtworkResponder.resolve(artUrl)`，URL 入口 Hook 优先，避免两套缓存覆写引擎互相打架。
- **6 套内置设计**：`violet / midnight / aurora / ocean / holo / pearl`，基于 `DesignSpec` 纯函数重合成，反复编辑不叠加旧图层。
- **图像管线**：Lanczos3 + sRGB 线性光重采样、2× 高清输出、原卡 alpha mask 保留圆角与透明区。
- **一键隐私素卡**：全局切换无徽标、无卡名的统一卡面，再点恢复原图。
- **批量套用 / 单卡还原**：对已识别卡片批量应用设计或逐张还原。
- **OneShot 兼容出口**：临时 root 单次导出场景，原地覆写 Glide 缓存并保留 inode / uid / gid / mode / SELinux 标签，是唯一显式写 Glide 缓存的位置。

**管理与诊断**
- **四页签（ApkUiKit · COUI 默认）**：状态 / 卡片 / 时间线 / 设置；四套皮肤 COUI / MIUIX / Mochi / Material 可实时切换，含主题色与磨砂底栏。
- **M0 探针位点编辑器**：不硬编码混淆类名，按当前 Wallet 版本配置 Hook 位点，避免每次更新都失效。
- **四文件跨进程桥**：`config.json` / `seen.json` / `status.json` / `artworks/<sha256>.png`，位于 Wallet 私有目录；`status.json` 在注入初期即写，便于诊断。
- **本地时间线**：记录换肤、还原、备份与状态事件；诊断报告一键落盘到时间线。

**为后续差异化功能预留的架构**
- `DesignSpec` 图层与参数分离、`CardIdentityResolver` URL 归一与别名解析、`HookSignatureSpec` 上下文区分（`list` / `tap`），支撑列表/刷卡双卡面、品牌基因保留换肤、新卡自动入包换肤、相似卡防混淆等扩展。完整规划见 [`WalletCanvas-实现文档.md`](https://github.com/uuapi/WalletCanvas/blob/master/docs/实现文档.md)。

---

## 安装

1. 需要 **Root + LSPosed（libxposed API 102）** 与 Google Wallet。
2. 从 [Releases](../../releases) 下载已签名 APK 并安装。
3. 在 LSPosed 中启用本模块，作用域勾选 **Google Wallet**（`com.google.android.apps.walletnfcrel`），重启 Google Wallet。
4. 打开模块 App →「状态」→「配置 Hook 位点」，按 [M0 探针指南](docs/M0-探针指南.md) 填写当前 Wallet 版本的卡面 URL 入口并保存。
5. 打开一次 Google Wallet 浏览卡片 →「卡片」页出现已识别 URL 后即可套用设计。

> **说明**：不同 Wallet 版本的卡面加载类与方法是混淆的，因此首次使用必须配置对应版本的 Hook 位点。配置一次后写入 `config.json`，Wallet 更新只需更新位点，无需重装模块。

---

## 构建

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease --offline --no-daemon
```

- JDK 21 · Gradle 9.7.1 · AGP 9.1.0 · Kotlin 2.4.20 · compileSdk 37.2 · minSdk 31 · targetSdk 36
- Release 由 CI 通过 [`uuapi/apkautosign@v1`](https://github.com/uuapi/apkautosign) 使用个人 keystore 签名，并以 `expected-cert-sha256` 校验证书指纹。
- CI 在签名前断言 APK 保留 `META-INF/xposed/{java_init.list,module.prop,scope.list}` 与 dex 中的 `com/uuapi/walletcanvas/XposedMain`，避免 R8 裁剪导致「装上了却没有任何 hook」。

### CI 所需仓库配置

| 类型 | 名称 | 说明 |
|---|---|---|
| Secret | `AUTOSIGN_KEYSTORE_BASE64` | 个人 keystore 文件 Base64 |
| Secret | `AUTOSIGN_KEYSTORE_PASSWORD` | keystore 密码 |
| Secret | `AUTOSIGN_KEY_ALIAS` | 签名别名 |
| Secret | `AUTOSIGN_KEY_PASSWORD` | key 密码 |
| Variable | `SIGNING_CERT_SHA256` | 期望签名证书 SHA-256（防 Secrets 配错） |

---

## 架构

```text
App 进程 (RootFs)                      Google Wallet 进程 (LocalFs)
  UI (ApkUiKit 4 页签)                    XposedMain → WalletArtHook
        │                                          │
        ▼                                          ▼
  ArtworkCoordinator ──► config.json ◄────── ArtworkResponder.resolve()
        │                seen.json ────────►        │
        │                status.json ◄───────       │
        ▼                artworks/<hash>.png        ▼
  ArtworkComposer                              原卡面 URL → file:// 替换
```

- **唯一写入口**：`ArtworkCoordinator` 负责编译设计、发布图片、更新映射、重启 Wallet。
- **唯一决策点**：`ArtworkResponder` 负责根据 `config.json` 返回替换 URI 或 `null`。
- **无重复实现**：不常驻覆写 Glide 磁盘缓存、不使用 `inotifyd`、不合成 journal、不维护第二套 WebUI。

---

## 致谢与许可

- [`andyching168/gwallet-cardart`](https://github.com/andyching168/gwallet-cardart)（MIT）：Glide 缓存覆写与一次性导出思路、原卡圆角/透明区保留。
- [`hxfuxyy/ZetaCard`](https://github.com/hxfuxyy/ZetaCard)：LSPosed 渲染层 Hook 与 6 套内置设计的用户可见效果参考。
- [`uuapi/ApkUiKit`](https://github.com/uuapi/apkuikit)（GPL-3.0）：COUI / MIUIX / Mochi / Material 四皮肤与组件。
- [`uuapi/apkautosign`](https://github.com/uuapi/apkautosign)（MIT）：CI 自动签名。
- [`uuapi/fcmfix`](https://github.com/uuapi/fcmfix)：四页签信息架构与 libxposed API 102 工程范式。

本工程采用 **GPL-3.0**（因链接 GPL-3.0 的 ApkUiKit），详见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)。

---

## 提交到 LSPosed 模块仓库

CI 发布的 tag 遵循 `<versionCode>-<versionName>`（如 `1-0.1.0`），符合 LSPosed 仓库规范。收录流程：

1. 在 https://modules.lsposed.org/submission 提交 `[submission] io.github.uuapi.walletcanvas` 并接受维护者邀请，创建 `Xposed-Modules-Repo/io.github.uuapi.walletcanvas`；
2. 在 `uuapi/fcmfix` 的 `mirror/modules.txt` 增加一行 `uuapi/WalletCanvas io.github.uuapi.walletcanvas`，并补充 `mirror/descriptions/io.github.uuapi.walletcanvas.txt`，由中心镜像流水线自动同步 Release 与文档。
