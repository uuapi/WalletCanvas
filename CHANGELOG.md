# Changelog

## 0.1.0

- 初始化 WalletCanvas LSPosed 模块工程（包名 `io.github.uuapi.walletcanvas`，libxposed API 102）。
- 实现效果级去重架构：唯一 `ArtworkResponder.resolve()` 决策点 + 四文件跨进程桥 + `ArtworkCoordinator` 唯一写入口。
- 实现配置驱动的 URL 入口 Hook 安装器、自适应位点缓存与异步限时注入。
- 实现唯一图像合成管线（Lanczos3 + sRGB 线性光重采样、原卡 alpha mask、6 套内置设计）。
- 实现 OneShot 临时 root 兼容出口（保留 inode / uid / gid / mode / SELinux 标签）。
- 实现 ApkUiKit 四页签 UI（状态 / 卡片 / 时间线 / 设置），默认 COUI 皮肤，支持四皮肤实时切换。
- 实现 M0 Hook 位点编辑器、一键隐私素卡、批量套用、配置备份与还原全部原图。
- 接入 `uuapi/apkautosign@v1` 签名与 Xposed 入口完整性断言；通过单测、Lint 与 Debug/Release 构建。
