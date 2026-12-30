Mymusic

轻量、干净、可定制的 Android 本地与多音源音乐播放器。

支持本地常见音频格式、多平台音源聚合、Apple Music 官方网页版 DRM 播放、多维度自动切源、可旁路均衡器、DSF/DFF 容器参数解析、桌面歌词、播放队列持久化、喜欢音乐同步与双通道应用更新。

仅用于个人学习与本地音乐管理。第三方音源接口存在稳定性与合规风险，请遵守对应平台条款与当地法律法规。

---

功能特性

多音源与自动切源

· 支持本地音乐，以及网易云、QQ 音乐、酷狗、Apple Music、汽水音乐等在线音源。
· 汽水音乐音源默认关闭，可在平台管理中手动开启。
· 无会员、播放失败或曲目不可播时，自动从其他已登录平台寻找最接近的可播版本。
· 切源匹配不再按搜索顺序，而是综合打分：
  · 歌名相似度
  · 版本标识（原版 / 翻唱 / Live / DJ / 变速 / 伴奏）
  · 歌手一致度
  · 时长接近度
  · 专辑名
· 已登录的 Apple Music 会员也纳入自动切源范围。

Apple Music 网页版

· 通过 Android WebView 加载 Apple Music 官方网页版，不依赖 MusicKit JS，也不需要在 App 内配置 .p8 开发者令牌。
· 仅保留手机版网页登录流程。
· 登录完成、页面加载、播放成功、退到后台时，将关键 Cookie 同步至主域并持久化。
· 冷启动或划掉后台重开后，重新加载对应地区页面，等待登录态恢复后再播放，不复用旧播放地址与旧 DRM 会话。
· 登录失效重登或切换地区时：
  · 清理相关 Apple 域的 Cookie、网页存储、缓存与过期本地凭证；
  · 保留歌单、设置及其他平台登录态；
  · 销毁并重建全新 WebView，不复用旧会话、不注入旧 Cookie。
· 旧临时凭证使用前会先校验，失效立即丢弃。
· “完成同步”仅在确认拿到有效新凭证后通过。
· 已区分提示：未登录、地区或 VPN 不一致、无订阅、网络异常、普通播放失败。
· 开启受保护媒体标识、硬件加速、媒体手势解锁与 RESOURCE_PROTECTED_MEDIA_ID 权限。
· Web 端完整播放上限为 AAC 256 kbps / 44.1 kHz / 16-bit；不支持无损或 Hi-Res。

音频引擎与均衡器

· 音频链路：

```text
解码 → Float PCM → 前级衰减 → 可选均衡器 → 纯峰值限幅 → PCM16 → AudioTrack / 输出
```

· 使用纯峰值限幅替代全段波形整形，避免高频互调失真、炸音与金属感。
· 阈值以下线性直通，输出前 clamp，防止 PCM16 溢出回绕与 NaN/Inf。
· 均衡器：
  · 默认启用，默认预设为 EocoEQ 哈曼参考；
  · 重置也恢复至该预设；
  · 支持真旁路，关闭或全 0dB 时不经过滤波器链；
  · Peaking Q 限制在 0.7 ~ 1.2，避免振铃；
  · Biquad 状态跨 buffer 保留；
  · 参数变化平滑过渡。
· 统一单一播放路径，禁止 WebView <audio> 与原生 AudioTrack 同时输出。
· 对齐解码、DSP、输出采样率；不一致时使用高质量重采样并重算滤波系数。
· 增大 AudioTrack 缓冲、独立高优先级音频线程、欠载补静音。
· 启停、暂停、Seek、切歌加入淡入淡出。
· 支持与其他应用混音播放，不粗暴抢占音频焦点。
· 拔掉耳机立即暂停。

DSD / DSF

· 当前完成 DSF/DFF 容器二进制参数解析与展示，尚未接入实际 DSD 解码播放。
· 支持展示：
  · 封装标准（如 Sony DSF / DSD256）
  · DSD 采样时钟（如 11.2896 MHz）
  · 位流编码顺序（1-bit LSB 优先）
  · 声道布局
  · 块/交织结构（如 4096 字节/声道）
  · 总采样点数
  · 音频数据块偏移（如 0x5C）
  · 文件总大小
  · 内嵌 ID3 版本
· 176.4 kHz / 32-bit 浮点为按 DSD256 推算的目标输出，不代表实时解码状态。
· DSD 专用设置仅对 DSF/DFF 生效，普通 PCM 与在线流自动旁路。


---

Apple Music 使用说明

1. 在登录页选择与 Apple ID 订阅地区一致的地区。
2. 选择手机版网页登录。
3. 完成 Apple ID 登录与双重验证。
4. 页面确认已登录后，点击「完成同步」。
5. 页面地区、Apple ID 订阅地区、VPN 出口地区应保持一致。
6. 切换地区或 VPN 后应重新加载对应地区页面，不要复用旧会话。
7. 登录失效后直接重登即可，无需清除软件数据；App 会自动清理旧 Apple 会话并重建 WebView。

Apple Music 完整播放依赖 Widevine DRM。部分定制系统 WebView 或旧内核可能不兼容，建议更新 Android System WebView 与 Google Play 服务。

---

快速开始

环境要求

· Android Studio
· JDK 17+
· Android SDK（以工程 compileSdk 为准）
· Node.js 18+（仅在本地调试第三方音源服务时需要）

构建

```bash
git clone https://github.com/3059591662waa-star/Mymusic.git
cd Mymusic
./gradlew assembleDebug
```

Release 构建：

```bash
./gradlew assembleRelease
```

APK 输出：

```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk
```

测试

```bash
./gradlew testDebugUnitTest
```


16 KB 页对齐说明

Android 15+ 设备会检查 16 KB 内存页兼容性。若出现 libandroidx.graphics.path.so 或 libdatastore_shared_counter.so 未对齐提示，请：

· 升级 AGP 至 8.5.1+；
· 使用 NDK r28+；
· 在打包配置中启用 16 KB 对齐；
· 清理缓存后重新构建 Release。

---

安全与隐私

· 已移除密码存储、自动填充及相关说明。
· 不保存账号密码，不记录相关明文日志。
· 分享临时音频仅存在于应用专属缓存目录，分享后自动删除。
· 不申请额外存储权限。
· 第三方平台登录 Cookie 仅保存在本地 WebView 存储中。

---

目录结构（参考）

```text
app/
 ├─ audio/        # 播放引擎、DSP、均衡器、音频焦点
 ├─ data/         # 音源适配、缓存、配置、数据库
 ├─ player/       # 播放队列、状态恢复
 ├─ ui/           # 页面、播放器界面、桌面歌词、设置
 └─ service/      # 后台播放与通知
```

实际包名与路径以工程为准。

---

免责声明

本项目不内置付费音乐破解能力，不鼓励下载或传播受版权保护的内容。所有第三方服务与接口由其提供方负责。Apple Music 播放受 DRM 保护，本项目仅通过官方网页版进行合法访问。使用前请遵守相关平台服务条款与当地法律法规。

---

GitHub 仓库 About 建议

Description

轻量 Android 音乐播放器：多音源聚合、Apple Music 网页版 DRM 播放、多维自动切源、EocoEQ 哈曼参考均衡器、DSF/DFF 参数解析、桌面歌词与自动更新。

Topics

```text
android music-player kotlin apple-music webview equalizer dsd dsplayer multi-source audio-dsp
```
