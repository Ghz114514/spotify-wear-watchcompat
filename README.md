# Spotify Wear · WatchCompat

在小米手表 5 上使用官方签名的 Spotify Wear。这个非官方 LSPosed 模块为缺少部分 Wear OS 组件的手表提供启动、手动配对、音频面板和表冠翻页兼容。

## v1.3.1 回退版

此版本用于对照与回退。打开「禁用表冠调音量」后，快速转动表冠可能导致首页列表卡顿。日常使用请优先选择[最新版本](https://github.com/Ghz114514/spotify-wear-watchcompat/releases/latest)。

1. 准备支持经典 Xposed API 82 的 LSPosed 和自行取得的官方 Spotify Wear。安装[模块 APK](https://github.com/Ghz114514/spotify-wear-watchcompat/releases/download/v1.3.1/WatchCompat-Spotify-LSPosed-v1.3.1.apk)。
2. 启用模块，作用域只选 Spotify（`com.spotify.music`）。强行停止 Spotify 后重新打开。若 Android 拒绝降级，只卸载模块，再安装此版本并重新启用。
3. 在普通播放器向上滑至首页列表，滚到底部，进入 **设置 → 表冠设置 → 禁用表冠调音量**。开启后可在沉浸页、普通播放器与首页间翻页，在首页顶部继续向上转可返回播放器。独立音量页保留调音量功能。

已在小米手表 5、Android 15 和 Spotify Wear 9.2.10.3028 上测试。表冠选项需要 Android 14 或以上，不保证其他系统及 Spotify 更新后仍可用。请自行评估运行时模块的兼容性和账号风险。

## 构建

使用 Windows、PowerShell 7、Android Studio JBR、Android SDK Platform 34 和 Build Tools 36.1.0。运行 `./get-api.ps1` 校验并准备 Xposed API 82，运行 `./test-hooks.ps1` 和 `./build.ps1`。自建 APK 使用自动生成的本地密钥，无法直接覆盖发布版。可用 `./test.ps1 -Apk 'C:\path\to\wear.apk'` 对自备样本做静态检查。

v1.3.1 APK SHA-256 为 `4CA1642B6A4A0E326A2B3429869155C25AF85BDA3368BD0F75C7089BAC7E80D9`。

[MIT](LICENSE) 适用于本项目原创代码与文档。仓库不包含 Spotify 安装包或签名密钥，与 Spotify、小米、Google 及 LSPosed 官方无隶属关系。
