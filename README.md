# Mymusic / Remix DSF Music Player

一个面向 Android 的本地与多音源音乐播放器，支持常见音频格式、DSD 音频播放、在线音源聚合与可配置 DSP 音效。

> 仅供个人学习与本地音乐管理使用。第三方音源接口存在稳定性与合规风险，请勿用于商业分发或批量下载侵权内容。

## 功能特性

- 本地音乐播放，支持 MP3 / FLAC / WAV / AAC / DSD（DSF / DFF）等格式
- 多音源搜索与聚合播放：QQ 音乐、酷狗音乐、汽水音乐、Apple Music 试听 / 授权链路
- 可配置音频焦点模式，支持与其他应用混音播放
- 均衡器与音频 DSP：前级衰减、峰值限幅、真旁路
- 桌面歌词、播放缓存管理
- 深色界面，适配移动端全屏二级页面

## 技术栈

- Android / Kotlin
- AudioTrack / MediaCodec / ExoPlayer（按模块使用）
- WebView + MusicKit JS（Apple Music Web 授权与试听链路）
- Node.js 本地服务：`qishui-api` 等第三方音源适配
- JUnit 单元测试

## 目录结构

```text
app/
 ├─ audio/        # 播放引擎、DSP、均衡器、音频焦点
 ├─ data/         # 音源适配、缓存、配置
 ├─ ui/           # 页面、播放器界面、桌面歌词
 └─ service/      # 后台播放服务
