# Spotify Wear · WatchCompat

给小米手表 5 用的 LSPosed 兼容模块。保留官方 Spotify Wear 安装包和签名，处理缺少部分 Wear OS 组件时的启动、登录和设备选择问题。还可以把播放器的表冠操作改成上下翻页。

**[下载 v1.3.2 模块 APK](https://github.com/Ghz114514/spotify-wear-watchcompat/releases/download/v1.3.2/WatchCompat-Spotify-LSPosed-v1.3.2.apk)**　·　[发布说明](https://github.com/Ghz114514/spotify-wear-watchcompat/releases/tag/v1.3.2)　·　[表冠实测](docs/rotary.md)　·　[反馈问题](https://github.com/Ghz114514/spotify-wear-watchcompat/issues)

> v1.3.2 修复了开启「禁用表冠调音量」后，快速转动表冠时首页列表明显卡顿的问题。已安装 v1.3.1 的用户可以直接覆盖更新模块，原来的开关状态会保留。

## 安装与登录

需要已启用的 LSPosed（支持经典 Xposed API 82），以及适合手表架构和系统的 **Spotify Wear 版**。模块没有桌面图标，不需要开启系统无障碍服务。

1. 如果已经装好官方签名的 Spotify Wear，保留现有安装和登录状态。首次安装请自行取得官方 Wear 版。分包应用要装齐匹配的分包。
2. 安装上方的模块 APK，在 LSPosed 中启用「Spotify Wear · 小米手表兼容」，作用域**只勾选 Spotify**（`com.spotify.music`）。
3. 强行停止 Spotify 后重新打开。已有账号登录状态时可直接使用。
4. 如果「在手机上继续」无法拉起手机浏览器，选择「其他登录方式」，在手机浏览器打开手表显示的官方配对地址，按页面提示输入配对码。配对码请勿发给他人。

模块只能在 Spotify 进程启动后生效。系统安装时报告缺少共享库、架构不匹配或签名冲突，需要先处理安装问题。卸载 Spotify 会清除本地登录状态和离线下载。

## 用表冠翻页

从有播放、上一首和下一首按钮的播放器向上滑，滚到首页列表底部，打开 **设置 → 表冠设置 → 禁用表冠调音量**。开关默认关闭，切换立即生效。此功能需要 Android 14 或更高版本。

| 所在页面 | 开启后转动表冠 |
| --- | --- |
| 沉浸播放 | 向下翻回普通播放器 |
| 普通播放器 | 向上进入沉浸播放，向下进入首页列表 |
| 首页列表 | 正常滚动。到顶后继续向上转，返回普通播放器 |
| 独立音量页 | 仍可调音量 |
| 其他列表 | 由 Spotify 自己处理滚动 |

需要恢复播放器原本的音量操作时，关闭同一个开关即可。模块保留表冠震动。翻页后有约 420 毫秒的间隔，避免一次转动连跳多页。

## 兼容性

| 测试环境 | 已验证范围 |
| --- | --- |
| 小米手表 5 · Android 15 · Spotify Wear 9.2.10.3028 | v1.3.2 冷启动进入已登录播放器、读取翻页设置、进入首页列表和连续滚动。实物表冠复测未感到原有卡顿 |
| Spotify Wear 9.1.78.2208 | 静态检查、分包扫描及方法匹配。未在这次测试中安装旧版 |

更新官方 Spotify Wear 后可以保留模块和作用域。模块会根据安装文件的变化重新匹配功能入口，无法唯一确认的入口会跳过。新版 Spotify 如果改动了内部实现或界面布局，部分功能可能失效。其他手表、固件及 Android 14 实机尚未验证。

<details>
<summary>模块在哪些情况下介入</summary>

- **启动和卡片**　Android 15 及以上系统拒绝应用读取指定的 Wear 配置时，让调用方继续使用默认值。不会改写全局设置，也无法为系统补装 Wear 卡片服务。
- **手机协同**　针对匹配到的 Wear 可达节点查询返回空集合。依赖 Google Wear 数据层的协同功能可能不可用。缺少手机浏览器接力组件时，保留配对页并提示手动操作。
- **音频设备**　Spotify 请求的音频面板或指定的蓝牙配对页面无法启动时，尝试打开普通蓝牙设置，再尝试系统设置。都不可用时返回取消。
- **触觉和表冠**　系统缺少对应的 Wear 触觉接口时提供三个触觉常量。翻页开关开启后，用 Spotify 当前窗口的控件判断所在页面。列表滚动沿用原生事件。
- **数据**　偏好和方法映射保存在应用私有目录。模块不向 Download 写入调试文件，不修改 Spotify 的签名、订阅或播放授权逻辑。

</details>

## 排查与回退

在 LSPosed 日志中搜索 `[WatchCompat]`。看到 `crown=ready paging` 表示翻页已开启，`crown=ready volume` 表示保留原生音量操作。出现 `crown=skip` 时，请附上系统和 Spotify 版本、触发步骤、对应的模块状态行。请勿公开完整日志、账号、配对码或设备地址。

暂时停用时，在 LSPosed 中关闭模块后重新启动 Spotify。需要[回退至 v1.3.1](https://github.com/Ghz114514/spotify-wear-watchcompat/releases/tag/v1.3.1) 时，若系统拒绝降级，只卸载兼容模块，再装旧版并恢复作用域。v1.3.1 开启翻页时可能重现列表卡顿。

## 自行构建

使用 Windows、PowerShell 7、Android Studio 自带的 JBR、Android SDK Platform 34 和 Build Tools 36.1.0。在项目根目录运行以下命令。

```powershell
./get-api.ps1
./test-hooks.ps1
./build.ps1
```

第一步从 [Xposed API 82](https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar) 获取编译接口并校验 SHA-256。接口包不会打入 APK。构建产物在 `dist/`，初次构建会在本地 `signing/` 生成签名密钥和口令。请妥善保存这两份文件，后续覆盖更新需要相同签名。自建密钥与公开发布版不同。

自备 Wear 样本时，可运行 `./test.ps1 -Apk 'C:\path\to\wear.apk'` 检查方法匹配。旧版分包回归的样本目录及测试方法见[开发与实测记录](docs/rotary.md#回归测试)。

| v1.3.2 校验项 | SHA-256 |
| --- | --- |
| 发布 APK | `7389DE5CDAEA18D57F975A1AF12BB9AB608B8F235DCC965937E2BA664F2CF8E7` |
| 模块签名证书 | `A2A38193EC032CD60974A3DD130F40F25967166E7DDA3452F3BB4CFB425CAAA6` |

## 声明

本项目为非官方社区适配，与 Spotify、小米、Google 和 LSPosed 官方无隶属关系。运行时模块可能带来兼容性和账号风险，请自行评估。仓库不提供 Spotify 安装包、音乐或第三方签名密钥。

项目原创代码与文档采用 [MIT 许可证](LICENSE)。
