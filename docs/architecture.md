# 架构与数据

[文档索引](README.md) · [扫描机制](scanning.md) · [开发与构建](build.md)

2026-12-14 按当前源码核对。接手前先看[交付状态与待办](handoff.md)。本页介绍代码归属和持久化范围，扫描算法及失败处理详见[扫描机制](scanning.md)。

## 工程结构

[settings.gradle](../settings.gradle) 包含 `app` 和 `daogenerator`。主应用以 Java 为主、Kotlin 为辅，沿用 Activity、Stage/Scene 和 Service。SQLite 由 GreenDAO 与手写扩展表共同管理。

| 目录 | 用途 |
| --- | --- |
| [主应用代码](../app/src/main/java/com/hippo/ehviewer/) | 应用初始化、网络、场景、服务、DAO 和业务策略 |
| [资源](../app/src/main/res) · [原生代码](../app/src/main/cpp) | 布局、主题、多语言、图标及 CMake 组件。`MissingTranslation` 已禁用，文案改动需手动核对各语言 |
| [单元测试](../app/src/test/java) · [解析样本](../app/src/test/resources) · [主机脚本](../tools) | [按改动选择验证](build.md#测试与回放)。样本优先合成 |
| [旧 DAO 生成器](../daogenerator) | 仍声明 schema 6，运行前会删除 DAO 目录，禁止直接执行 |
| [商店描述](../fastlane/metadata/android) · [上游资料](../feedauthor/README.md) | 中英文介绍、历史原文和旧版应用更新清单 |
| [GitHub Actions](../.github/workflows) · [Azure Pipelines](../azure-pipelines.yml) | 构建和元数据检查。分支条件、签名与本机流程分别核对 |

## 代码入口

下表以 `app/src/main/java/com/hippo/ehviewer/` 为主包。先找到发起操作的界面，再定位执行请求、持久化和恢复状态的代码。

| 功能 | 入口与职责 |
| --- | --- |
| 启动 | [SplashActivity.kt](../app/src/main/java/com/hippo/ehviewer/ui/splash/SplashActivity.kt)、[MainActivity.java](../app/src/main/java/com/hippo/ehviewer/ui/MainActivity.java)、[EhApplication.java](../app/src/main/java/com/hippo/ehviewer/EhApplication.java)。目录、数据库和旧库合并就绪后才恢复归档任务 |
| 请求与解析 | [EhClient.java](../app/src/main/java/com/hippo/ehviewer/client/EhClient.java) 分发，[EhEngine.java](../app/src/main/java/com/hippo/ehviewer/client/EhEngine.java) 执行。URL、数据结构和解析分别看 [client/data](../app/src/main/java/com/hippo/ehviewer/client/data)、[client/parser](../app/src/main/java/com/hippo/ehviewer/client/parser) |
| 追更与书签 | [SubscriptionDraw.java](../app/src/main/java/com/hippo/ehviewer/ui/scene/gallery/list/SubscriptionDraw.java)、[BookmarksDraw.java](../app/src/main/java/com/hippo/ehviewer/ui/scene/gallery/list/BookmarksDraw.java) → [LocalUpdateService.java](../app/src/main/java/com/hippo/ehviewer/subscription/LocalUpdateService.java) → [LocalFollowRepository.java](../app/src/main/java/com/hippo/ehviewer/subscription/LocalFollowRepository.java) |
| 任务与边界 | [LocalRefreshJobStore.java](../app/src/main/java/com/hippo/ehviewer/subscription/LocalRefreshJobStore.java)、[LocalBaselineQueue.java](../app/src/main/java/com/hippo/ehviewer/subscription/LocalBaselineQueue.java)、[SubscriptionRepository.java](../app/src/main/java/com/hippo/ehviewer/subscription/SubscriptionRepository.java)、[LocalGlobalCursorStore.java](../app/src/main/java/com/hippo/ehviewer/subscription/LocalGlobalCursorStore.java) |
| 列表与详情 | [GalleryListScene.java](../app/src/main/java/com/hippo/ehviewer/ui/scene/gallery/list/GalleryListScene.java) 维护来源与首屏快照，[LocalFollowUpdatesScene.java](../app/src/main/java/com/hippo/ehviewer/ui/scene/gallery/list/LocalFollowUpdatesScene.java) 展示追更汇总，[GalleryDetailScene.java](../app/src/main/java/com/hippo/ehviewer/ui/scene/gallery/detail/GalleryDetailScene.java) 在详情显示成功后记已读 |
| 数据与设置 | [EhDB.java](../app/src/main/java/com/hippo/ehviewer/EhDB.java)、[dao](../app/src/main/java/com/hippo/ehviewer/dao)、[Settings.java](../app/src/main/java/com/hippo/ehviewer/Settings.java)、[AdvancedFragment.java](../app/src/main/java/com/hippo/ehviewer/ui/fragment/AdvancedFragment.java) |
| 下载与连续阅读 | [DownloadsScene.java](../app/src/main/java/com/hippo/ehviewer/ui/scene/download/DownloadsScene.java)、[下载控制器与适配器](../app/src/main/java/com/hippo/ehviewer/ui/scene/download/part)、[DownloadReadingQueue.java](../app/src/main/java/com/hippo/ehviewer/reader/DownloadReadingQueue.java)、[DownloadGalleryActivity.java](../app/src/main/java/com/hippo/ehviewer/ui/DownloadGalleryActivity.java) |
| 阅读队列 | [ReadingQueueManager.java](../app/src/main/java/com/hippo/ehviewer/reader/ReadingQueueManager.java) 串行处理进度与清理，[ReadingQueueRepository.java](../app/src/main/java/com/hippo/ehviewer/reader/ReadingQueueRepository.java) 写库，[ReadingQueueScene.java](../app/src/main/java/com/hippo/ehviewer/ui/scene/reading/ReadingQueueScene.java) 展示与管理 |
| 归档与恢复 | [ArchiverDownloader.kt](../app/src/main/java/com/hippo/ehviewer/download/ArchiverDownloader.kt)、[ArchiverDownloadService.kt](../app/src/main/java/com/hippo/ehviewer/download/ArchiverDownloadService.kt)、[ArchiverDownloadCompleter.kt](../app/src/main/java/com/hippo/ehviewer/download/ArchiverDownloadCompleter.kt)、[RestoreDownloadPreference.kt](../app/src/main/java/com/hippo/ehviewer/preference/RestoreDownloadPreference.kt) |
| JM 与登录 | [JmClient.java](../app/src/main/java/com/hippo/ehviewer/jm/JmClient.java)、[IdentityCookiePreference.java](../app/src/main/java/com/hippo/ehviewer/preference/IdentityCookiePreference.java)、[IgneousUtils.java](../app/src/main/java/com/hippo/ehviewer/client/IgneousUtils.java) |
| 应用更新 | [MainActivity](../app/src/main/java/com/hippo/ehviewer/ui/MainActivity.java) 与 [AboutFragment](../app/src/main/java/com/hippo/ehviewer/ui/fragment/AboutFragment.java) 共享 [AppUpdater](../app/src/main/java/com/hippo/ehviewer/updater/AppUpdater.kt)。[UpdateClient](../app/src/main/java/com/hippo/ehviewer/updater/UpdateClient.java) 独立请求 GitHub，[UpdateRelease](../app/src/main/java/com/hippo/ehviewer/updater/UpdateRelease.java) 筛选版本与附件，[UpdateDialog](../app/src/main/java/com/hippo/ehviewer/ui/dialog/UpdateDialog.kt) 在前台展示进度、处理授权并调用系统安装器。[更新渠道与 CI](build.md#持续集成和应用更新) |

调整网络接口时同步检查编号、分发、参数和解析样本。保留 `METHOD_SCAN_SUBSCRIPTIONS = 29`、`METHOD_GET_EDIT_COMMENT = 30`，运行 [EhClientMethodTest](../app/src/test/java/com/hippo/ehviewer/client/EhClientMethodTest.java)，覆盖 E、EX、登录状态和分页。

## 浏览请求和更新请求

| 场景 | 实现及失败处理 |
| --- | --- |
| 书签命中标签 | [BookmarkTagMarkerPolicy.java](../app/src/main/java/com/hippo/ehviewer/subscription/BookmarkTagMarkerPolicy.java) 把书签复制成只读规则。`GalleryListScene` 与云收藏 `FavoritesScene` 在进入、返回、书签变更和自动中文切换时刷新。`matchGallery()` 合并 HTML 的 `tgList` 与 API 的 `simpleTags` |
| 列表补取 | [HomeBookmarkTagSupplement.java](../app/src/main/java/com/hippo/ehviewer/client/HomeBookmarkTagSupplement.java) 仅在有匹配规则且 `simpleTags == null` 时按需补取，每批最多 25 本。使用独立 GID 和访问参数，成功仅复制标签。失败保留网页数据，取消或中断继续传播 |
| 分割线时间精度 | [FeedTimestampSupplement.java](../app/src/main/java/com/hippo/ehviewer/client/FeedTimestampSupplement.java) 按需细化首屏顶部和边界附近的时间，只复制时间与精度。补取失败仍可浏览，首屏时间不可靠时不提交本次已读 |
| 更新检查 | `EhEngine.getGalleryListForUpdate()` 使用严格的列表和秒级元数据校验，缺数据会中止该项。共享扫描由 [UnifiedGlobalScan.java](../app/src/main/java/com/hippo/ehviewer/subscription/UnifiedGlobalScan.java) 在内存中判断覆盖，后续逐项提交，详见[提交条件](scanning.md#请求与提交完整性) |

书签标记的分类简写由 `BookmarkQueryNormalizer` 显式开启。组合书签逐个匹配正向标签，语言采用普通浏览策略，详见[显示规则](usage.md#在线列表书签标签标记)。诊断和更新扫描走原有解析入口，不能用命中标记判断整个查询是否匹配。

`Match.displayLabel()` 和 `BookmarkTagMarkerLabels` 使用当前词库处理标准名称及半角、全角冒号的部分译名。自定义名和完整译名保留。标签绑定不写 DAO、不请求网络。列表与网格共用 `BookmarkTagGroup` 和纯 Java `BookmarkTagLayout`，使用 12sp 单行圆角标签、两排和 `+N`，支持主题、RTL 与完整无障碍描述。云收藏与本地收藏使用不同 viewType，回收时清除旧提示。

`GalleryListScene` 保存用户确认的书签名。`BookmarksDraw` 在绑定列表、长按菜单和删除确认框时调用 `BookmarkTagMarkerPolicy.displayBookmarkName()`，不把译名写回 `QuickSearch`。标签长按菜单和管理页共用 `LocalFollowScene.confirmUnfollow()`，只有确认后才调用 `LocalFollowRepository.remove()`。

## 数据库与范围

当前 [DaoMaster.java](../app/src/main/java/com/hippo/ehviewer/dao/DaoMaster.java) 的 `SCHEMA_VERSION = 18`。新建库从 `DaoMaster.createAllTables()` 进入。存量升级由 `EhDB.DBOpenHelper.onUpgrade()` 调用 `upgradeDB()`，按旧版本连续执行后续分支。导入旧备份也复用这个升级入口。

| 表 | 用途 |
| --- | --- |
| `LOCAL_FOLLOW_TAG` | 设备追更标签 |
| `QUICK_SEARCH` | 书签栏保存的搜索条件，与按 GID 和页码记录的 `BOOKMARKS` 分表存储 |
| `DOWNLOADS`、`DOWNLOAD_LABELS`、`DOWNLOAD_DIRNAME` | 下载条目、下载标签及 GID 与本地目录名的映射 |
| `FEED_CHECKPOINT` | 同步、打开、重置和首页手动边界，保存 previous/current |
| `LOCAL_UPDATE_STATE` | 计数、状态、检查时间、错误 |
| `LOCAL_UNREAD_GALLERY` | 各来源未读 GID |
| `LOCAL_FOLLOW_UPDATES` | 仍有本地追更未读关系的漫画展示资料与首次发现时间 |
| `LOCAL_FOLLOW_READ` | 当前追更标签已读的 GID，在各站点共享，取消追更时移除 |
| `LOCAL_BOOKMARK_READ` | 本机书签已读的 GID，按书签 ID 去重，删除书签或更改查询时清理 |
| `LOCAL_FOLLOW_SCAN_GAP` | 每个账号、站点和标签待补齐的扫描区间，起点保存在原同步 checkpoint |
| `LOCAL_GLOBAL_CURSOR` | 全局扫描停止位置 |
| `LOCAL_REFRESH_JOB`、`LOCAL_REFRESH_META` | 任务快照、结果时间、未读行号与已删书签 ID 上限 |
| `LOCAL_BASELINE_QUEUE` | 自动基线队列 |
| `READING_QUEUE` | 最近阅读及进度 |
| `SUBSCRIPTION_TAG_CACHE`、`SUBSCRIPTION_TAG_UPDATE_STATE` | 旧服务器聚合扫描数据 |

追更、书签主体、计数和未读记录为设备全局。同步 checkpoint 与全局游标按账号和 E/EX host 区分。打开边界使用 `shared` 跨账号共享。切换账号不等于换成一套完全隔离的未读数据。

`FEED_CHECKPOINT` 的唯一键为账号、来源类型、来源键及查询签名。`advanceCheckpoint()` 将旧 current 移至 previous。`establishCheckpoint()` 只细化基线，不制造打开历史。

边界精度通过 `FeedBoundaryCodec` 写入现有 GID 文本列的 `@fb1:` 标头，时间字段仍为 Unix 秒，旧纯 GID 列表继续可读。显示使用独立 `FeedMarkerPolicy` 的新增/旧内容/不确定判断，更新计数仍走原严格扫描策略。`FeedTimestampSupplement` 在普通浏览请求中按需补取顶部与边界分钟，仅发布成功取得的时间元数据。页面等待边界加载并使用请求来源和 helper 身份隔离迟到响应。GalleryInfo 的复制、JSON、CSV 和带标记的 Parcelable 尾部保存显式精度。

`LocalFollowRepository` 在一次查询中读取作者追更的未读计数、计数状态、GID 和最大 rowid。`GalleryListScene` 同时保留点击时显示的角标，使用进入快照决定按 GID 定位、隐藏分割线或读取时间边界。首次成功加载的首屏未覆盖进入时的更新时提示一次。页面状态保存进入快照和提示状态，沿用成功打开列表后的整批未读清理。详见[打开列表与分割线](scanning.md#打开列表与分割线)。

删除关联状态依赖仓库方法，新增删除入口必须同时清理主记录、未读、checkpoint 和基线。数据库变更必须核对 `EhDB.DBOpenHelper.onUpgrade`、两套扩展 schema、备份恢复、存量升级及相应测试。

### 升级路径

| 目标 schema | 入口 | 回归重点 |
| --- | --- | --- |
| 11 | [SubscriptionSchema.java](../app/src/main/java/com/hippo/ehviewer/subscription/SubscriptionSchema.java) | 沿用 7–10 的扩展表，补未读检测时间、任务阶段、请求间隔与游标 |
| 12、13 | [ReadingQueueSchema.java](../app/src/main/java/com/hippo/ehviewer/reader/ReadingQueueSchema.java) | 建阅读队列及顺序索引，再补当前页和总页数 |
| 14 | [GalleryTagsSchema.java](../app/src/main/java/com/hippo/ehviewer/dao/GalleryTagsSchema.java) | 检查 `Gallery_Tags` 是否已有 `LOCATION`，兼容已有该列的备份 |
| 15、16 | `SubscriptionSchema.upgradeToV15()`、`upgradeToV16()` | 先建追更更新卡片表，再按有效未读关系重建卡片、索引、触发器和角标 |
| 17 | `SubscriptionSchema.upgradeToV17` | 处理孤立关系、跨站已读、旧缺口、非中文语言进度及可恢复精确数的书签。验证失败回滚后能重试 |
| 18 | `SubscriptionSchema.upgradeToV18()` | 在同一事务中建书签已读表和跳过已读 GID 的触发器，保留原未读、检查记录和进度。可重复执行 |

`LOCAL_REFRESH_META` 的 `resume_queue_signature` 保存逐项任务的队列签名，用来核对暂停前后的来源、成员和顺序。`unread_last_rowid` 保存未读记录分配过的最大行号，避免删除后的行号被新作品复用。两者随各自的任务或未读事务写入，不随数据库备份迁移。旧库没有这些键时，首次恢复从头复查，新增行号从已有记录与当前毫秒时间的较大值之后分配。

书签删除和状态清理在同一事务执行。`LOCAL_REFRESH_META.bookmark_deleted_id` 记录已删除的最大书签 ID。新增、批量添加与导入都从现存和已删 ID 的最大值向后分配，防止旧请求命中新书签。写入同步、基线、检查状态或打开结果前，先在事务内核对 `QUICK_SEARCH` 中的 ID 与查询签名。重命名保留原签名。

schema 18 只记录升级后清除的书签未读关系。旧版本已清除的 GID 无法重建，首次补查另一站点时可能重新出现。既有站点的进度保留。书签已读记录和已删 ID 上限均留在本机。

## 数据库导出与导入

[ExportDataPreference.java](../app/src/main/java/com/hippo/ehviewer/preference/ExportDataPreference.java) 调用 `EhDB.exportDB()` 新建导出库并复制选定记录。`AdvancedFragment` 从外部数据目录列出文件。`EhDB.importDB()` 遇到高于当前 schema 的文件会拒绝，低版本文件可能被直接升级并改写版本号。验证和恢复应使用副本，保留原件。

| 数据 | 导出 | 导入 |
| --- | --- | --- |
| 下载记录、标签与目录映射 | 复制三张表 | 由下载管理器合并。`importDownloadDirname()` 只填缺失或空映射，保留当前非空目录名，不探测 SAF 或移动文件 |
| 历史、本地收藏、过滤项 | 复制 `HISTORY`、`LOCAL_FAVORITES`、`FILTER` | 依各自的写入和去重逻辑合并 |
| 搜索书签 | 复制 `QUICK_SEARCH` | 跳过本机已有的同名书签，新增项经 `insertQuickSearch()` 建立基线 |
| 页码书签 | 复制 `BOOKMARKS` | `importDB()` 对应段仍为 `TODO`，不能承诺恢复 |
| 追更标签 | 复制标签和加入时间，检查时间置零 | 跳过已有标签，新标签用导入时刻创建新身份并初始化基线 |
| 阅读队列 | 复制 GID、队列顺序、当前页、总页数 | 按原顺序遍历，仅对下载管理器中存在的 GID 调用 `markRead()` |
| 黑名单、标签词库 | 导出逻辑未复制 `Black_List`、`Gallery_Tags` 的数据 | 导入逻辑能读取来源库中已有的记录 |
| 本机同步状态、偏好和漫画文件 | 未读、已读、缺口、卡片、checkpoint、全局游标、任务状态、SharedPreferences 和文件不随数据库导出 | 新条目按本机规则初始化，文件另行保留。下载目录仍在时可尝试[恢复下载项](usage.md#恢复下载列表) |

`importDB()` 分阶段合并各类数据，不能假设中途失败会整体回滚。检查备份时要核对实际行和导入分支，仅有空表不能证明数据已迁移。单独的 [LocalFollowJson.java](../app/src/main/java/com/hippo/ehviewer/subscription/LocalFollowJson.java) 只处理追更标签，格式及替换风险见[追更导入导出](usage.md#追更导入导出)。

## 追更更新漫画页

`LocalFollowRepository` 和 [LocalFollowUpdatesRepository](../app/src/main/java/com/hippo/ehviewer/subscription/LocalFollowUpdatesRepository.java) 共用 `LOCAL_UNREAD_GALLERY` 的本地追更关系。抽屉按标签计数，汇总页按 GID 分页并关联仍未读的标签。SQLite 插入和删除触发器维护展示资料的生命周期，详情已读只处理本地追更来源。单个标签的扫描、下载和打开操作继续使用各自原有事务。

schema 15→16 为未读关系增加来源/GID 索引和触发器。迁移保留有未读关系的旧卡片，补建仅有 GID 的卡片，重算追更角标。旧卡片的独立已读时间和历史标签字段仅为结构兼容而保留。新库和导入库使用同一套 schema，备份范围沿用既有规则。

schema 16→17 为跨站已读和分页缺口增加本机同步表。迁移恢复旧库仍能定位的缺口，并重新按加入时刻检查曾混用中文进度的非中文语言标签。旧版已清除且未留下 GID 的记录无法重建。数据库导出继续只复制追更标签，新导入的标签使用新的追更身份。

## 书签手动重置状态

两类重置共用 `LocalUpdateGate` 和 `LocalBaselineResetPolicy`。批量更新与重置互斥。重置下限跨账号和站点保存在 `FEED_CHECKPOINT`，写入同步历史时仍用实际内容顶部。删除来源会清理关联下限。详见[书签重置](scanning.md#手动重置书签扫描起点)和[追更重置](scanning.md#手动重置追更扫描起点)。

书签按 `shared / BOOKMARK_RESET / 书签 ID / 查询签名` 保存。`EhDB` 先取得书签锁，再由 `LocalFollowRepository` 在事务中写入下限，移除旧基线队列和书签全局游标。未读、检查时间及打开边界保留。重命名保留下限，查询条件变化会重建状态。

## 追更手动重置状态

`resetFollowBaselines()` 按 `shared / LOCAL_FOLLOW_RESET / 标准化标签 / 固定中文查询签名` 保存下限。同时推进 `LOCAL_FOLLOW_OPEN`，清空追更未读、卡片、扫描缺口、旧队列和追更全局游标，计数归零并清除旧错误。保留已有检查时间，缺失状态补零。后续打开时取页面顶部、已有阅读边界和重置下限中的较新者，避免迟到响应撤销重置。

## 下载、JM 与登录

### 下载分页与阅读

- [DownloadPaginationPolicy](../app/src/main/java/com/hippo/ehviewer/ui/scene/download/part/DownloadPaginationPolicy.java) 统一计算页码、适配器条数与双向位置映射。分页开启且当前列表超过 500 本才分页，其他页的位置返回 `-1`。`DownloadPaginationController` 同步指示器与每页条数，视图销毁时解绑。
- 页码或每页数量改变前，控制器先退出多选。`DownloadListPolicy.resolveSelection()` 将勾选位置映射到的条目与适配器记录的稳定 GID 逐一核对。任一项越界、缺失或不匹配都会中止整批操作，删除和移动对话框持有已核对的列表副本。
- 搜索和排序在副本上执行，结果回主线程后按当前 GID 过滤。增删先同步筛选副本并修正页码，再通知适配器。无筛选时保留管理器原列表。合并查询进度时只读现存目录，迟到回调排除已删项目。
- `DownloadReadingQueue` 保存打开时的候选顺序，主线程复制候选元数据，后台检查文件，切换前再核实下载记录。`READING_QUEUE` 则保存最近阅读和进度。`ReadingQueueEligibility` 要求下载完成、`archiveUri` 为空且本地目录存在。外部归档和 `local-album:` 相册不会进入自动删除队列。
- 普通和下载阅读器共用 [GLRootView](../app/src/main/java/com/hippo/lib/glview/view/GLRootView.java)。渲染线程在 `eglChooseConfig` 直接返回 `EGL_NOT_INITIALIZED` 时补一次初始化。刷新率控制见 `util/ReadingRefreshRate.java`。
- [ImageDownloadTimeout](../app/src/main/java/com/hippo/ehviewer/spider/ImageDownloadTimeout.java) 对图片和取址请求分别限制连接、读和写的等待时间。设置值 `0` 按默认 10 秒处理。[EhHosts](../app/src/main/java/com/hippo/ehviewer/client/EhHosts.java) 保留自定义和内置地址优先级，DoH 与系统 DNS 在有界线程池中共用一次查询时限。`DownloadTorrentManager.kt` 为 `.torrent` 后缀预留 UTF-8 字节，限制文件名为 255 字节。
- [SpiderQueen](../app/src/main/java/com/hippo/ehviewer/spider/SpiderQueen.java) 先从预览页获取 pToken，缺失时每个任务最多补查一次多页查看器。保留有效的旧值，缺项不前移。图片页和 showpage 请求共用下载间隔。图片传输失败时按[重试规则](usage.md#图片种子与归档)处理。断流时撤销缓存编辑，直接写文件时只清理本次已打开的目标。
- [预览解析](../app/src/main/java/com/hippo/ehviewer/client/parser/GalleryDetailParser.java) 按 CSS 横纵偏移定位缩略图，沿用旧版单图解析。相同地址共用 Conaco 的缓存键，单张解码图按每像素 4 字节估算，上限 8 MiB。预览请求只带站点根地址作为来源，错误页不写入缩略图缓存。
- [列表恢复](../app/src/main/java/com/hippo/widget/ContentLayout.java) 同步保存数据列表副本、分页边界副本与下一页信息。总页数未知时仍推进已加载页数。恢复时检查边界数量、顺序与末尾位置。边界无法还原时把已有条目合为一页，数据已随进程丢失时才重新请求。追更与书签的扫描进度和阅读边界独立管理。

### 归档与下载恢复

[LimitsRequestState](../app/src/main/java/com/hippo/ehviewer/widget/LimitsRequestState.java) 让侧栏刷新、归档 GP 查询和配额重置共用请求状态。未获取费用时 `HomeDetail.resetCost()` 返回 `-1`。重置只接受同一次刷新返回的正数报价，失败或取消请求后需重新获取费用。

[归档页解析](../app/src/main/java/com/hippo/ehviewer/client/parser/ArchiveParser.java) 使用 `#db` 下的标题和 `dltype` 表单识别原档与重采样。归档页缺少余额时复用侧栏请求，将四项 GP 收入之和标为累计所得。未登录、关闭配额显示或解析不完整时隐藏。关闭对话框会取消选项请求并解绑侧栏回调。

新归档任务的恢复信息存于 `Settings` 的 SharedPreferences。字段调整必须覆盖暂停、继续、进程重启和完成导入。无保存 URL 的旧系统任务由 `LegacyArchiverDownloadCompleter` 处理，新下载器跳过这些任务并保留其记录。

新任务的 ZIP 与解压目录使用 GID/taskId 唯一命名，Settings 保存文件归属和待导入阶段。旧唯一标题文件继续使用，旧共享标题文件保留并要求独立重下。新旧归档共用全页导入执行器，按原图片文件名稳定排序。完整复制到临时目标后备份并替换同页所有旧扩展，失败尝试恢复旧页。全部页面及数据库提交成功后才通知完成和清理恢复记录。失败保留 ZIP，可重试本地导入。导入占用期间同 GID 普通下载等待，任务所有权校验防止迟到回调影响新任务。旧同名冲突集合先整组保存，避免迁移中断后误认共享文件归属。

“恢复下载项”通过 `RestoreDownloadPreference` 依次读取文本、CBOR 和 `ComicInfo.xml` 的身份信息。`DownloadRestorePolicy` 按 GID 去重，每批最多 25 项。元数据补取失败可用目录名或 GID 继续恢复，取消则传播中断。`GalleryApiParser` 的跳过不可用项选项限于恢复，更新扫描仍严格校验。

### 外部查询与登录

JM 使用独立内存 CookieJar，清除 EH 到 WebView 的 Cookie 同步拦截器并禁用缓存。不要为 JM 错误改动 EH 登录数据。API、网页选择器和 CDN 的实际可用性需联网单独验证。

IGNEOUS 刷新使用应用共享网络配置，删除旧值后请求新值。空值和 `mystery` 都不可用。该操作无法保证解决代理或账号权限问题。

## 上游同步

2026-12-14 在本地 `80cd52b` 基础上比对了上游 [`2.0.2.9` 到 `2.0.2.11`](https://github.com/xiaojieonly/Ehviewer_CN_SXJ/compare/2.0.2.9...2.0.2.11) 的 9 个提交。下次从 `14528362` 开始比对，同时核对已单独移植的[预览修复](https://github.com/xiaojieonly/Ehviewer_CN_SXJ/commit/1c92ca6fee561b3660192b839fe4d7258718e5e3)和上游随后对超时实现的[回滚](https://github.com/xiaojieonly/Ehviewer_CN_SXJ/commit/c43c866bc179c81f6af9629640b15e603664dc8a)。功能移植未必形成 Git 合并提交，不能只靠共同祖先判断进度。

| 上游目标 | 当时记录的对象 | 已纳入和需要保留的差异 |
| --- | --- | --- |
| [`2.0.2.11`](https://github.com/xiaojieonly/Ehviewer_CN_SXJ/releases/tag/2.0.2.11) | `14528362f2605c4a536e1a411aeb8702f6a5120d` | 归档、取图与换源、DNS、解码及列表恢复。公告中的预览修复在标签后 `1c92ca6f`。本地保留 OkHttp 分操作超时、Java 版 HomeDetail、AGP 9.3.1、manbo 版本和更新清单 |
| `2.0.2.9` | `ef6da25779321a78e95dbb83637478fe5a93cbf3` | 阅读器 EGL、归档恢复顺序、图片读超时、下载分页和种子文件名。`2.0.2.8` 的在线列表状态保存改动已在目标标签撤回，当时 `ContentLayout` 与目标一致 |
| `2.0.2.7` | `b1eab7b4d7cced55490584e71bc3bf3bfc0d925d` | 下载恢复与 JNI 修复，保留本地导入筛选和更新扫描的严格解析。未引入未使用的后台任务骨架及目录时间工具 |
| `2.0.2.6` | `dfe356244d234c91f2bf65af60903f80b407a838` | 表站图床内置地址与本地导入筛选。保留自定义 Hosts 优先级、IPv6、EX、DoH 及连续阅读逻辑 |
| `2.0.2.5` | `c16c1d579808bf77aba3d61f0ee5a9d34273a28b` | LOCATION 迁移、下载控制器、本地相册与阅读刷新率。上游 schema 8 不能覆盖本地迁移链 |

早期记录中，`2.0.2.4`（`e99590da6e69e3a8a37b847a8e3df3eb8f5cb22a`）对应本地合并 `e4fac386`，随后 `2.0.2.5` 经 `57c5788c` 和 `a73f92af` 合入。旧提交号仅供历史定位，当前克隆不一定包含这些对象。

下次同步按下列顺序处理。

1. 先确认目标标签和对象，分别比对上次目标到新目标、上次目标到当前分支的差异。早期合并与验证细节见[按日期记录](../说明.md)。
2. 逐项核对 manbo 包身份、固定签名、应用更新与发布入口、构建配置、数据库迁移、追更与书签、阅读队列、JM、IGNEOUS、旧归档兼容。不要覆盖本地 README、恢复已删除的 `GalleryListTagsSyncTask` 或引入生成器二进制。
3. 按[验证矩阵](build.md#测试与回放)回归请求编号、解析、存量数据和本地功能。记录实际移植范围、保留差异、目标对象和仍未验证的路径。
