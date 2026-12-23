# SPlayer Next Android (`splayer-android`)

非官方原生 **Android 移植版**（当前版本 **`0.6.0`**，`versionCode 26`，包名 `app.splayer.mobile`），功能与协议参考桌面端 [SPlayer-Dev/SPlayer-Next](https://github.com/SPlayer-Dev/SPlayer-Next) 稳定版基线 **`v1.2.1`**。

> **声明 / Disclaimer**
> - 本项目为**非官方**个人开源移植，与原作者及各音乐平台无隶属关系。
> - 应用**不内置**任何第三方音源脚本、Cookie、账号密钥（含 Last.fm 密钥）或受版权保护的音频内容。
> - 仅供学习交流与个人本地/合法授权音频播放使用；请遵守所在地区法律法规与各平台服务条款。

---

## 0.6.0 更新

[下载签名 APK](https://github.com/duchesg/splayer-android/releases/download/v0.6.0/SPlayer-Next-0.6.0.apk) · [版本说明](https://github.com/duchesg/splayer-android/releases/tag/v0.6.0) · [使用指南](GUIDE.md)

- **音乐库与发现**。音乐库展示唱片封套，歌手与专辑可按网格浏览。原「在线」入口改名为「发现」。横滑私人 FM 可切换到「今日精选」，歌单由本机收藏和最近播放生成。
- **播放与歌词**。迷你播放栏新增环形进度，播放页随封面取色。支持逐字轻抬、长音强调和远处歌词模糊。普通逐行歌词默认按时间估算逐字进度，保留原有逐字时间。
- **独立设置页**。输入「同时播放」「逐字」或「EQ」快速定位设置。修复了切换到播放页后搜索框粘贴菜单仍悬在屏幕上的问题。

## 核心特性

### 曲库与离线
- 本地目录/文件授权扫描（SAF，无需全盘文件访问），**Room v4** 主存储 + 旧数据无损迁移。
- 歌手 / 专辑 / 碟号与音轨排序、单音频 **CUE** 分轨及分轨歌词、本机标签覆盖编辑。
- **听歌书签**（记住播放位置并支持提前回退）、拖拽排序（歌单/队列）、多选批量操作（加队列/歌单/下载/喜欢/移出）。
- JSON 曲库备份与预览合并、离线下载队列（断点续传、独立音质、导出）与 **LRU 音频缓存**（`128M / 256M / 512M / 1 GB` 可选）。

### 播放引擎与音效
- 在「播放工具」或「设置 → 播放与音效引擎」打开「允许与其他应用同时播放」，可在刷视频时继续听歌。
- **Media3 双轨播放器**：无缝播放、下一曲预载、交叉淡化、暂停/恢复微淡入淡出、25fps FFT 频谱。
- **应用内 DSP 管线**：10 段均衡器、前置增益、8 组预设、ReplayGain / 动态响度均衡、软限幅器、变速变调、A-B 循环。
- **音频流信息面板**：采样率 / 位深 / 比特率 / 声道 / 编码 / 输出设备 / Spatializer 状态 / 耳机断开自动暂停。
- **睡眠定时**：preset、自定义 `1–240` 分钟及「**播完这首再停**」（优先于单曲循环 / 交叉淡化 / FM 续播）。
- **点歌队列策略**：可分别为搜索结果与普通列表设置「载入整列」或「仅插入播放」。

### 逐字歌词引擎
- 解析增强 LRC、TTML、YRC、明文 LYS / QRC / KRC、ASS、SRT 及 MP3 内嵌同步 USLT；支持逐字扫光高亮、估算模式、翻译/音译开关、单曲偏移微调、拖动预览、点击跳转。
- 多来源优先级（同名文件 / 本地歌词库 / 内嵌 / 在线）与格式排序、在线候选搜索匹配（Room 缓存 + 永久手动绑定）、元信息行过滤、轻量简繁转换。
- SAF 导出（LRC / 增强 LRC / TTML）、多行复制与 `1080px` PNG 歌词海报生成、歌词页屏幕常亮开关。

### 在线音源、账号与自建库
- **SPlayer / LX 脚本宿主**：加密隔离存储、80 行环形日志、有限次崩溃恢复、联网单独授权、音质切换、跨源手动补充歌词/封面/评论。
- **网易云音乐**：WebView 官网登录（Keystore 加密保存会话）、每日推荐、**私人 FM**（默认/熟悉/探索/场景模式、`fm_trash` 不喜欢、心动模式）、云歌单增删改订阅、拉取喜欢与可选双向同步、评论来源切换。
- **QQ 音乐 / 酷狗**：访客公开搜索（含专辑/歌手/歌单与分页）、公开音频回退与歌词；暂未接入两家个人扫码登录。
- **自建曲库与记录**：Subsonic / Navidrome / Jellyfin / Emby 浏览与 scrobble；**Last.fm**（用户自备 API 密钥，Keystore AES-GCM 保护）；GitHub Releases 更新检查。

### 界面与 Android 系统适配
- **Jetpack Compose Material 3**：深浅 / 纯黑 / 动态取色；参考主流播放器重构音乐库、发现页、播放页（封面态 + 独立沉浸歌词态）与迷你栏。
- **Android 系统集成**：
  - 挖孔避让胶囊悬浮歌词（支持字号、底色不透明度、译文开关、锁定穿透与实时刷新）
  - 下拉控制中心磁贴「SPlayer 播放」
  - 4 项桌面图标长按快捷方式（继续播放 / 私人 FM / 心动模式 / 听歌书签）
  - 圆角深浅自适应桌面小组件
  - 细腻系统触感反馈（无额外权限，可关闭）
  - 「系统与设备适配」面板（刷新率 / 挖孔 / 圆角 / Spatializer / 后台保活与通知指引）
  - 从文件管理器 `ACTION_VIEW (audio/*)` 打开音频，以及分享公开歌曲链接

---

## 构建说明

- **环境要求**：JDK 17、Gradle 8.13、Android SDK Platform 36、Build Tools 36.0.0（仓库不含 Gradle Wrapper、SDK、签名密钥或缓存）。
- 配置 `ANDROID_HOME`（或创建 `local.properties` 指向本地 SDK），在根目录运行：
  ```bash
  gradle :app:assembleDebug
  gradle :app:assembleRelease
  ```
- **签名配置**（见 `app/build.gradle`）：
  - 默认读取项目上层 `../signing/local.p12` 和 `../signing/password`（alias `splayerlocal`）。
  - 也可通过环境变量 `SPLAYER_SIGN_KEY` 与 `SPLAYER_SIGN_PASS_FILE` 指定自己的密钥与密码文件；未配置时输出未签名 Release APK。
  - **请务必自行妥善保管签名密钥，切勿提交到仓库。**

### 自动化检查
- 运行 `checks/Run.ps1`（需传入 `-JdkHome`、`-PlatformJar`、`-JsonJar`），覆盖源码安全、加密、本地/内嵌/逐字歌词、匹配导出、播放、多选与云歌单逻辑（468 项 JVM 断言和离线 JS 检查）。
- 改动 `runtime/bridge.js` 后，请在 `runtime/` 下运行 `npm ci --ignore-scripts && node build.mjs` 重新生成 `app/src/main/assets/tools.js`。

---

## 隐私与安全边界
- 应用使用系统文件选择器（SAF），不申请全盘文件访问；不自动上传本地歌曲标题或音频进行联网匹配。
- 第三方脚本默认停用且默认禁止联网，须用户显式授权；不同脚本间隔离存储。
- 歌曲分享仅附带网易云 / QQ / 酷狗公开页面链接，绝不分享私人脚本解析地址。
- 厂商私有状态栏/灵动岛歌词接口不在本项目接入范围内，本项目遵循官方 Android 媒体会话与悬浮窗规范。

---

## 开源许可与致谢
- 原项目 **SPlayer-Next** © `imsyy` 及贡献者，采用 **GNU AGPL-3.0** 协议（见 [LICENSE](LICENSE)）。
- 本移植版同样以 **AGPL-3.0** 开源。
- Lucide 图标及前端加密/压缩组件许可分别见 `app/src/main/assets/LUCIDE.txt` 与 `app/src/main/assets/THIRD_PARTY.txt`。

### 协助开发（AI 辅助）
- **ChatGPT / Codex（OpenAI）**：早期架构搭建、核心播放与音源/歌词引擎移植、阶段性对照评估。
- **Antigravity（Google DeepMind）**：后续功能补齐、网易云云歌单与 FM 强化、MD3 与主流布局重构、Android 系统集成适配、真机联调与整理发布。
