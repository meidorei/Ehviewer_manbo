# EhViewer manbo

![应用图标](fastlane/metadata/android/en-US/images/icon.png)

基于 [EhViewer_CN_SXJ](https://github.com/xiaojieonly/Ehviewer_CN_SXJ) 的 Android 客户端分支。支持浏览、搜索、收藏和下载画廊，可以在本机跟踪标签和保存的搜索，集中查看未读更新，并按下载列表顺序连续阅读。

[下载发布版本](https://github.com/meidorei/Ehviewer_manbo/releases) · [使用指南](docs/usage.md) · [常见问题](docs/troubleshooting.md) · [维护交接](docs/handoff.md) · [全部文档](docs/README.md)

## 开始使用

1. 长按标签选择**追更**。要保存一组搜索条件，先执行搜索，再打开右侧**书签栏**点“+”。新条目从加入时开始统计。
2. 在追更栏或书签栏点刷新，选**全局中文扫描**可同时检查两栏。也能逐标签、逐书签或只检查一个书签，任务支持暂停、继续和停止。
3. 在追更栏点**追更更新**查看未读。合著作品只列一次，卡片显示仍未读的来源。打开作者列表后，只清除该作者在进入前已有的未读。成功显示完整详情后，这本漫画在所有追更标签下都标为已读。

追更和书签都保留全部已发现的未读画廊 ID（GID）。超过 20 本时角标显示 `20+`。如果扫描未覆盖到上次进度，追更更新页会单独提示。[清空、重置与已读范围](docs/usage.md#未读数字和联动已读)

| 想做什么 | 入口与注意事项 |
| --- | --- |
| 在列表里找命中的书签标签 | [在线列表与云收藏](docs/usage.md#在线列表书签标签标记)会标出匹配的标签。组合查询只命中一部分也可能显示 |
| 找回上次浏览位置 | [追更和书签分割线](docs/usage.md#列表分割线)记录上次成功打开的位置，首页标记由自己重置 |
| 调整搜索语言或查 JM 资料 | [自动追加中文](docs/usage.md#自动追加中文)保留已有正向语言条件。[JM 号查询](docs/usage.md#jm登录和应用更新)支持编号和作品链接 |
| 离线阅读 | [下载与阅读队列](docs/usage.md#阅读队列与下载)支持分页、连续阅读、归档续传、本地相册导入和页码记录。Android 11 起可选阅读刷新率 |
| 换机或恢复下载 | [备份与恢复](docs/usage.md#备份与恢复)区分追更 JSON、数据库备份和从已有文件恢复下载项 |

**阅读队列自动删除默认关闭。** 开启后，超过容量的旧漫画会连同整个本地下载目录一起永久删除。只想移除队列记录时选“移出阅读队列”。

## 当前版本

2026-12-31 核对了 [应用配置](app/build.gradle) 和 [数据库版本](app/src/main/java/com/hippo/ehviewer/dao/DaoMaster.java)。

| 项目 | 源码配置 |
| --- | --- |
| 系统要求 | Android 6.0（API 23）及以上 |
| 本机维护变体 | `appReleaseDebug` |
| Debug applicationId | `com.ehviewer.manbo.debug` |
| versionName / Debug versionCode | `178 / 178` |
| 数据库 schema | `18` |

[下载 Debug v178 通用 APK](https://github.com/meidorei/Ehviewer_manbo/releases/download/v178/EhViewer-manbo-v178-debug.apk) · [发行说明](https://github.com/meidorei/Ehviewer_manbo/releases/tag/v178) · [签名与文件校验记录](说明.md#2026-12-31-构建-debug-v178)

**v178 新增[应用自动更新](docs/usage.md#更新应用)。** 从 v177 或更早版本升级时，请先手动下载上方 APK 覆盖安装。之后冷启动会检查 [GitHub Releases](https://github.com/meidorei/Ehviewer_manbo/releases)，确认后下载并校验 APK，再交给系统安装。

v177 修复书签跨站漏更和未读误清，减少重复补查，详见[追更与书签扫描](docs/scanning.md)。[Debug v176](说明.md#2026-12-23-构建-debug-v176) 包含列表与小屏操作优化，以及上游 `2.0.2.11` 的预览、图片下载、归档和列表恢复修复。

[Debug v175](说明.md#2026-12-05-整合上游-2029-与-debug-v175) 整合了上游 `2.0.2.9` 的阅读器、下载分页、图片读超时和种子文件名修复。[Debug v174](说明.md#2026-12-05-修复追更计数与扫描基线) 修复追更漏计、跨站已读和书签角标。[v174 历史安装包](https://github.com/meidorei/Ehviewer_manbo/releases/download/v174/EhViewer-manbo-v174-debug.apk)

[Debug v177 历史安装包](https://github.com/meidorei/Ehviewer_manbo/releases/tag/v177) · [版本核对方法](docs/troubleshooting.md#为什么检查更新和发布页显示的版本不同)

## 开发与交接

- 首次接手先读[维护交接](docs/handoff.md)，了解构建前提、近期验证范围和待验收事项。项目约定见 [AGENTS.md](AGENTS.md)。
- 改动前从[架构与数据](docs/architecture.md)定位代码。追更、书签、翻页和阅读边界另见[扫描与未读机制](docs/scanning.md)。
- 编译、测试、签名核验和 USB 覆盖安装按[开发与构建](docs/build.md)操作。历史产物、测试结果与限制见[变更与验证记录](说明.md)。

## 来源与许可

项目起源于 seven332/EhViewer。当前源码已整合上游 [`2.0.2.11`](https://github.com/xiaojieonly/Ehviewer_CN_SXJ/releases/tag/2.0.2.11) 的预览、取图、归档和列表恢复修复，保留 manbo 的应用身份、更新入口及本地功能。详见[上游同步](docs/architecture.md#上游同步)。

项目许可证见 [LICENSE](LICENSE)，版权声明见 [NOTICE](NOTICE)。第三方组件保留各自许可证。历年公告、鸣谢及支持资料见[上游资料索引](feedauthor/README.md)。
