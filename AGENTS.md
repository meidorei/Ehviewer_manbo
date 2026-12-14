# EhViewer manbo 工作约定

适用整个仓库，先核对目标目录的补充指令。用中文沟通。计划模式中的问题须等用户亲自选择，不设超时或代选。修改前看 `git status --short` 和相关 `git diff`，保留已有工作。历史版本、测试和 APK 记录仅供定位。

## 按任务查阅

在开始对应操作前读相关章节和源码。Java 包路径相对 `app/src/main/java/com/hippo/ehviewer/`。

- 功能与使用说明看[使用指南](docs/usage.md)。实现、数据库、备份恢复和上游合并看[架构与数据](docs/architecture.md)。涉及追更、书签、分页、未读或阅读边界时同看[扫描机制](docs/scanning.md)。
- 新增、修改或评审 Android 界面时查阅 [MD3 项目参考](.codex/skills/ehviewer-md3/SKILL.md)。默认沿用现有 XML、View 和主题，只处理需求涉及的界面，不做全局改版。
- Gradle、APK、设备、签名、隐私采集、样本脱敏或提交打包，先看[开发与构建](docs/build.md)相应章节。构建和真机异常另查[排错与限制](docs/troubleshooting.md)。
- 整理书库时按[项目技能](.codex/skills/organize-ehviewer-v3/organize-ehviewer-skill-mega/SKILL.md)操作。维护技能只用合成样本，不读取真实书库或操作手机。
- 接手项目先看[维护交接](docs/handoff.md)。整理文档或查历史时从[文档索引](docs/README.md)和[变更记录](说明.md)定位对应部分。保留 `docs/archive`、`feedauthor` 的历史原文、第三方文档及许可证。

## 实现与数据保护

- `app` 沿用 Java/Kotlin 和 `Activity + Stage/Scene + Service`，按包内风格局部修改，不擅自迁移架构。下载、阅读和存储兼顾 Android 版本及存量数据。缓存及生成物不作源码依据。
- 修改站点协议时核对 `client/EhEngine.java`、`client/data`、`client/parser`，覆盖 E-Hentai、ExHentai、登录态、分页和解析样本。增改或合并请求时查 `EhClient.java` 编号唯一性及分发，运行 `EhClientMethodTest`，保留 `METHOD_SCAN_SUBSCRIPTIONS = 29` 和 `METHOD_GET_EDIT_COMMENT = 30`。
- 用户可见文案同步默认资源及涉及的语言。`MissingTranslation` 已关闭。
- 表、字段、索引或持久化语义变化要查 `EhDB.DBOpenHelper.onUpgrade`、`SubscriptionSchema`、相关 `ReadingQueueSchema`、备份恢复和存量升级。禁止直接执行 `:daogenerator:executeDaoGenerator`，旧 schema 6 生成器会先删除 DAO 目录。确需生成时先核对定义、迁移和全部 DAO 定制，取得明确授权。
- 归档恢复字段在 `Settings` 的 SharedPreferences，覆盖暂停、继续、进程重启和完成导入。无已保存 URL 的旧任务交给 `LegacyArchiverDownloadCompleter`，新下载器跳过且不得清理。核对 `ArchiverDownloader`、`ArchiverDownloadService` 和 `ArchiverDownloadCompleter` 的配合。
- 追更和书签分别回归 `LOCAL_FOLLOW` 与 `BOOKMARK` 的已读范围、checkpoint 和全局扫描降级。保留全部未读 GID，追更栏按标签计数，超过 20 显示 `20+`，更新页按 GID 合并当前来源。覆盖不全单独提示。
- 扫描完整成功才提交 checkpoint、全局游标及未读结果。暂停、停止、网络失败、分页 URL 重复或时间戳异常均不得部分提交。复用 `subscription` 纯 Java 策略并补测试。
- 合并上游先核对同步基线和三方差异，不用历史标签推定最新状态。逐项保留 manbo 身份、更新入口、固定签名、追更/书签、阅读队列、JM、IGNEOUS 和旧归档兼容，不直接覆盖本地实现。

## 按风险验证

- 纯文档和规则检查链接、编码、一致性及差异，不升版本、不构建 APK。策略改动运行对应单测，网络解析跑解析器及样本测试，持久化跑 schema、迁移及相关策略测试并核对升级恢复，UI 资源至少编译 `appReleaseDebug` 并说明真机验收情况。
- 新测试优先纯 Java，尺寸、绘图参数和策略换算优先包内纯函数。未经明确授权不改全局 Gradle 配置或升级依赖。测试核对当次 `app/build/test-results/testAppReleaseDebugUnitTest/TEST-*.xml` 的 tests、failures、errors 和 skipped。区分 Robolectric 初始化受阻和断言失败，未执行的测试不能算通过。
- 本机默认只用 `appReleaseDebug`。未明确要求不得构建、安装、启动、检查或卸载 Release、手机正式版或其他包。编译、测试、最终 APK 核验、安装、真机交互及视觉验收分别报告。

## 构建、签名与设备

- 按[环境和签名预检](docs/build.md#先检查环境和签名)核实主机账户、JDK 21 和 Android SDK。同一任务环境未变可复用已核实路径，每次命令仍显式设置进程环境并使用规定 Wrapper 参数。涉及安装、自动下载或环境变更先说明方案并等明确同意。
- 每次组装前核实主机 `USERPROFILE`、`.android/debug.keystore`、Debug signingConfig、别名、口令和文档固定证书 SHA-256。缺失或不符立即停，禁用临时签名。未经明确授权不新建、复制、移动、替换、删除或重生成签名文件。换机只可授权迁移同一份并重新核验。
- 仅新 APK 任务预检通过后、首次构建前递增一次 Debug `output.versionCodeOverride`，同步数字 `versionName`、`README.md`、`说明.md`、`docs/build.md`。重试不重复升版。交付或安装前按[最终核验](docs/build.md#组装与-apk-核验)检查 APK、元数据、包名、版本、签名、大小和摘要。
- 真机操作先按[USB 指南](docs/build.md#usb-覆盖安装)核对当次授权设备和 `com.ehviewer.manbo.debug`。获准安装后用 `-r` 保留数据，前后核对包名及版本。签名冲突先停止安装并排查，不卸载绕过。改 applicationId 前说明新旧包不会互相覆盖。

## 隐私和交付

- 手机数据库及 WAL/journal、备份、清单、归组、预览、截图、日志及所有衍生产物只放仓库根的 `.private/<任务名>/<日期时间>/`。写入前用 `git check-ignore` 验证预期文件、`git ls-files -- .private` 确认无跟踪。缺少忽略规则先补齐复查，已跟踪则停止并说明，禁止 `git add -f`。
- 最少采集，不导出整个私有目录或额外读取 Cookie、账号、搜索库，不删除旁文件绕过一致性。真实数据禁止提交、推送、上传、发布、混入项目或技能包、CI 附件。仅报告必要路径、字段、数量和脱敏摘要。共享文档用占位符，不写个人路径或设备标识。
- 私钥、实际密码、令牌和 Cookie 不进源码、文档、样本或日志。CI 用秘密变量和受保护的签名文件，保留原签名要求。样本优先合成。提交、推送或打包前按[内容检查](docs/build.md#样本与提交检查)核查实际候选、暂存内容和归档成员。发现敏感项先排除并说明，清理、重写历史或删除仓库须单独授权。
- 修改代码、资源、构建配置、功能或本规范时同步 `说明.md`，记录范围、版本、当次验证、未测项和限制。相关行为变化同步对应专题文档。交付前核对本次差异和 `git diff --check`，未跟踪或被忽略的文档另查内容、链接和空白。
