# 开发、构建与验证

[文档索引](README.md) · [维护交接](handoff.md) · [架构与数据](architecture.md) · [变更记录](../说明.md)

本机默认只用 `appReleaseDebug`，包名 `com.ehviewer.manbo.debug`。命令示例适用于仓库根目录的 PowerShell，按任务范围选用。先读 [AGENTS.md](../AGENTS.md)，核实主机账户、工具链及本次授权。纯文档任务可直接看[版本与最小验证](#版本与最小验证)。

## 构建参数

2026-12-23 核对 [app/build.gradle](../app/build.gradle)、[根构建文件](../build.gradle)、[gradle.properties](../gradle.properties)、[DaoMaster.java](../app/src/main/java/com/hippo/ehviewer/dao/DaoMaster.java) 和本机 Wrapper 配置。

| 项目 | 配置值 |
| --- | --- |
| 本机 Gradle Wrapper / 仓库声明的 Android Gradle Plugin | 9.5.0 / 9.3.1 |
| Kotlin Android / Parcelize | 2.2.10 / 2.1.0 |
| Java / Kotlin JVM target | 21 / 21 |
| compileSdk / targetSdk / minSdk | 35 / 30 / 23 |
| NDK | 30.0.15729638 |
| ABI | armeabi-v7a、arm64-v8a、x86、x86_64 |
| namespace | `com.hippo.ehviewer` |
| Debug applicationId | `com.ehviewer.manbo.debug` |
| versionName / Debug versionCode | 178 / 178 |
| Release applicationId / versionCode | `com.ehviewer.manbo` / 112（仅配置参考） |
| GreenDAO schema | 18 |

2026-12-31 Debug 版本升至 178，加入应用自动更新，沿用 v177 的数据库 schema 18。见 [v178 构建记录](../说明.md#2026-12-31-构建-debug-v178)。历史版本在[变更记录](../说明.md)中按日期查找。编译输出会被后续构建覆盖，交付前重新核验实际文件。

Google Services 和 Crashlytics 插件仅在 `app/google-services.json` 存在时启用。Firebase 依赖仍在构建文件中声明，不能仅凭缺少配置文件判断分析功能是否禁用。

## 先检查环境和签名

### 换机和离线构建

**普通克隆缺少 Wrapper 的两个文件。** 仓库跟踪 `gradlew` 和 `gradlew.bat`，[.gitignore](../.gitignore) 排除了 `gradle/wrapper/gradle-wrapper.jar` 与 `gradle/wrapper/gradle-wrapper.properties`。本机核对到的分发为 `gradle-9.5.0-bin.zip`。其他机器先确认这两个文件的来源、完整性和版本，再查看已有缓存。

1. 只读核实真实账户和 JDK 21、Android SDK 的绝对路径。`JAVA_HOME`、`ANDROID_HOME`、`USERPROFILE`、`local.properties` 及 `Join-Path $env:LOCALAPPDATA 'Android\Sdk'` 只能作为候选。不要使用临时沙箱账户。
2. 核对 SDK Platform 35、NDK `30.0.15729638` 和本机已有 Build Tools、CMake、Platform-Tools。历史构建用过 Build Tools `36.0.0`、CMake `3.22.1`，AGP 曾自动补装 Platform-Tools `37.0.1`。这些历史值不能证明本机已安装。
3. 核对实际 `GRADLE_USER_HOME` 下的 `wrapper/dists`、依赖缓存和所需 SDK 组件。示例使用 `--offline`。若分发缺失，Wrapper 仍可能联网。缺少工具、依赖或可能触发自动下载时，先说明版本、用途、免安装替代、来源、关键命令、落盘绝对路径、位置限制、权限、影响和撤销方法，等用户明确同意后操作。
4. 同一任务中主机、账户与工具链未变时可以复用核实过的路径。每次命令仍在实际进程中显式设置环境。换机或路径失效时重新核实，不改全局配置，不自动切换工具版本。

### 进程环境与固定证书

将三个占位符替换为已核实的本机绝对路径。以下示例只设置当前进程。先核对 `app/build.gradle` 中的 `hostDebugKeystore` 与 `signingConfigs.debug`，确认主机密钥路径、别名、`storePassword` 和 `keyPassword` 与既定配置一致。交互核验时按提示输入库口令，不把实际凭据写入命令或日志。

```powershell
$buildUserProfile = '<主机用户目录>'
$buildJdk = '<已核实的 JDK 21 根目录>'
$buildSdk = '<已核实的 Android SDK 根目录>'
foreach ($buildPath in @($buildUserProfile, $buildJdk, $buildSdk)) {
    if ([string]::IsNullOrWhiteSpace($buildPath) -or $buildPath -match '[<>]' -or
        $buildPath -notmatch '^(?:[A-Za-z]:[\\/]|\\\\[^\\]+\\[^\\]+)') {
        throw '请先填写并核实三个本机绝对路径'
    }
}
$env:JAVA_HOME = $buildJdk
$env:ANDROID_HOME = $buildSdk
$env:USERPROFILE = $buildUserProfile
$debugKey = Join-Path $buildUserProfile '.android\debug.keystore'
$requiredPaths = @(
    "$buildJdk\bin\java.exe",
    "$buildJdk\bin\javac.exe",
    "$buildSdk\platforms\android-35\android.jar",
    "$buildJdk\bin\keytool.exe",
    "$buildJdk\release",
    $env:ANDROID_HOME,
    $debugKey,
    'gradle\wrapper\gradle-wrapper.jar',
    'gradle\wrapper\gradle-wrapper.properties'
)
foreach ($requiredPath in $requiredPaths) {
    if (-not (Test-Path -LiteralPath $requiredPath)) {
        throw "缺少构建依赖：$requiredPath"
    }
}
if ((Get-Content -LiteralPath "$buildJdk\release" -Raw) -notmatch '(?m)^JAVA_VERSION="21(?:[.+-][^"]*)?"\r?$') {
    throw '必须使用已核实的 JDK 21'
}
& "$buildJdk\bin\keytool.exe" -list -v -keystore $debugKey -alias androiddebugkey
if ($LASTEXITCODE -ne 0) { throw 'Debug keystore 核验失败' }
```

每次组装前使用上述 JDK 的 `keytool.exe` 检查主机签名。证书 SHA-256 应与下列固定值一致，比较时忽略大小写和冒号。

```text
af169dcf1d3e44c326b55a1c631c371d3adfe06b8bed34839f03a89cf1f1e9df
```

`keytool -list` 可核对别名与证书，不能替代检查私钥口令和最终 APK 验签。每次组装前必须重新确认主机 `USERPROFILE`、`.android/debug.keystore`、Debug signingConfig、`androiddebugkey`、两项口令与证书 SHA-256。缺失、无法核实或不一致时停止组装。禁止以临时账户或自动生成的签名替代。

未经明确授权，不新建、复制、移动、替换、删除或重新生成主机 keystore 及本地 `test.key`。换机只能在获准后安全迁移同一份签名文件并重新核验。若 SDK 访问受限，先查实际权限和路径。遵守当前执行环境的授权流程，不换账户或提权绕过。

## 版本与最小验证

修改前先看 `git status --short`、相关 `git diff` 和已暂存的差异。保留已有工作。根据交付目标选择步骤。

| 本次目标 | 版本处理和验证 |
| --- | --- |
| 文档、规则 | 保持版本，检查链接、锚点、UTF-8、示例、差异及 `git diff --check`。新文件单独检查，不启动 Gradle 或构建 APK |
| 仅编译、测试 | 保持版本。按[测试与回放](#测试与回放)选择用例，UI 和资源改动至少编译 `appReleaseDebug` |
| 交付新 APK | 签名预检通过后、首次构建前将 Debug `output.versionCodeOverride` 递增一次，同步数字 `versionName`、[首页](../README.md)、[说明](../说明.md)和本页。重试不重复升版。若之后才追加 APK 需求，在组装前补齐预检与升版 |

所有 Gradle 命令使用核实过的 Java 启动 Wrapper，保留 `--no-daemon --no-problems-report --max-workers=1`。在每个命令进程先执行上方环境设置。常规编译示例如下，运行时间较长时继续等待同一进程。

```powershell
$env:JAVA_HOME = $buildJdk
$env:ANDROID_HOME = $buildSdk
$env:USERPROFILE = $buildUserProfile
& "$buildJdk\bin\java.exe" -classpath gradle\wrapper\gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:compileAppReleaseDebugJavaWithJavac --offline --no-daemon --no-problems-report --max-workers=1
if ($LASTEXITCODE -ne 0) { throw '编译失败' }
```

禁止直接执行 `:daogenerator:executeDaoGenerator`。[旧生成器](../daogenerator/src/main/java/com/hippo/ehviewer/daogenerator/EhDaoGenerator.java) 声明 schema 6，生成前会删除 DAO 目录。确需生成时先核对全部定制、迁移与备份恢复，再取得用户明确授权。

## 测试与回放

[测试源码](../app/src/test/java/com/hippo/ehviewer)与[解析样本](../app/src/test/resources)按改动范围选取。下面是代表性检查，涉及多条路径时合并执行。

| 改动范围 | 建议起点 | 额外检查 |
| --- | --- | --- |
| 追更、书签与边界 | [扫描回归场景](scanning.md#回归场景) | 跨站、补页、清空和重新加入，结合 SQLite 回放 |
| 请求分发与解析 | `EhClientMethodTest`、`UpdateGalleryListParserTest`、`TorrentParserTest` 和对应解析样本 | E / EX、登录态、分页、空页、异常时间及取消。请求编号 29、30 保持原含义 |
| 数据持久化 | `ReadingQueueSchemaContractTest`、`DownloadDirnameImportTest`、相应 schema 和迁移用例 | 新库、旧库升级、失败重试、旧备份导入、现有目录映射不被覆盖 |
| 下载与阅读 | `ImageDownloadTimeoutTest`、`DownloadPaginationPolicyTest`、`MyPageChangeListenerTest`、`DownloadReadingQueueTest`、`DownloadTorrentFileNameTest` | 首次翻页、搜索换适配器、断流、删除候选和长文件名 |
| 归档与恢复 | `ArchiverTaskFilePolicyTest`、`ArchiveImportExecutorTest`、`ArchivePageInstallerTest`、`DownloadRestorePolicyTest` | 暂停继续、重启、同名文件、导入失败、旧无 URL 任务 |
| UI 和资源 | 编译 Debug，核对默认资源与涉及的语言 | 真机主题、手势、长文本、旋转或恢复另报，编译不能代替交互验收 |
| 应用更新 | `UpdateReleaseTest`、`UpdateClientTest` | 正式版筛选、版本号、下载重定向、取消、截断、摘要、包名和签名。另验收权限返回和系统安装器 |

### 运行单测并核对当次 XML

完整任务如下。筛选时在任务名后加 `--tests 'com.hippo.ehviewer.subscription.*'` 等参数并记录实际选择。确保没有其他任务同时写同一报告目录。

```powershell
$env:JAVA_HOME = $buildJdk
$env:ANDROID_HOME = $buildSdk
$env:USERPROFILE = $buildUserProfile
$testStart = [DateTime]::UtcNow
& "$buildJdk\bin\java.exe" -classpath gradle\wrapper\gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:testAppReleaseDebugUnitTest --offline --no-daemon --no-problems-report --max-workers=1
$testExit = $LASTEXITCODE
$testEnd = [DateTime]::UtcNow
$reportDir = 'app/build/test-results/testAppReleaseDebugUnitTest'
$reports = @(Get-ChildItem -LiteralPath $reportDir -File -Filter 'TEST-*.xml' -ErrorAction Stop |
    Where-Object { $_.LastWriteTimeUtc -ge $testStart -and $_.LastWriteTimeUtc -le $testEnd })
if ($reports.Count -eq 0) { throw "没有当次测试 XML，Gradle 退出码 $testExit" }
$totals = [ordered]@{ tests = 0; failures = 0; errors = 0; skipped = 0 }
foreach ($report in $reports) {
    [xml]$testXml = Get-Content -LiteralPath $report.FullName -Raw -Encoding UTF8
    foreach ($metric in @('tests', 'failures', 'errors', 'skipped')) {
        $totals[$metric] += [int]$testXml.testsuite.GetAttribute($metric)
    }
}
$totals
if ($testExit -ne 0 -or $totals.failures -or $totals.errors) { throw '请核对 Gradle 错误与失败报告' }
if ($totals.tests -le $totals.skipped) { throw '没有实际执行的测试' }
```

时间筛选只用于排除旧文件，还要检查任务是否实际执行、报告类名与所选用例是否一致。`UP-TO-DATE`、缓存复用、依赖未解析或 Robolectric 初始化失败时，按实际情况说明。独立 JUnit 报告单列。`SubscriptionSchemaTest` 带类级 `@Ignore`，跳过用例不能计入通过。详见[测试排错](troubleshooting.md#测试为什么在执行主体前失败)。

### 主机 SQLite 回放

使用已核实的 Python 3 解释器在仓库根目录运行对应脚本。前两项直接读取源码中的 SQL，后面三项要先准备本次生成的输入。只使用合成数据，不打开真实书库。

| 脚本 | 输入与覆盖范围 |
| --- | --- |
| [test_follow_updates_sqlite.py](../tools/test_follow_updates_sqlite.py) | 追更未读、合著来源、卡片触发器及旧库迁移 |
| [test_gallery_tags_migration.py](../tools/test_gallery_tags_migration.py) | LOCATION 列迁移与建表一致性 |
| [verify_bookmark_reset_sqlite.py](../tools/verify_bookmark_reset_sqlite.py) | 先运行 `BookmarkBaselineResetTest` 和 `FollowBaselineResetTest`，核实 `app/build/reports/` 下 `bookmark-reset` 与 `follow-reset` 各自的 `sql-trace.json` |
| [verify_download_dirname_sqlite.py](../tools/verify_download_dirname_sqlite.py) | 先运行 `DownloadDirnameImportTest`，核实当次 `app/build/reports/dirname-import/` 下的 JSON |
| [verify_follow_regressions.py](../tools/verify_follow_regressions.py) | 先按同样 Wrapper 参数执行 `:app:bundleAppReleaseDebugClassesToRuntimeJar`。需要本次 `classes.jar`、JDK、Android 35 的 `android.jar` 和缓存内的 GreenDAO、Fastjson、Kotlin 标准库 |

这些脚本覆盖生产 SQL 或已编译代码，Android 端的数据库升级、存储访问和进程恢复仍需单独验证。

## 组装与 APK 核验

仅在新 APK 任务中执行，先完成当次签名预检及版本同步。

```powershell
$env:JAVA_HOME = $buildJdk
$env:ANDROID_HOME = $buildSdk
$env:USERPROFILE = $buildUserProfile
& "$buildJdk\bin\java.exe" -classpath gradle\wrapper\gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleAppReleaseDebug --offline --no-daemon --no-problems-report --max-workers=1
if ($LASTEXITCODE -ne 0) { throw 'APK 组装失败' }
```

固定输出为 `app/build/outputs/apk/appRelease/debug/app-appRelease-debug.apk`。元数据为同目录 `output-metadata.json`。示例工具路径使用 Build Tools 36.0.0，请先核实本机实际版本和路径。

```powershell
$env:JAVA_HOME = $buildJdk
$env:ANDROID_HOME = $buildSdk
$env:USERPROFILE = $buildUserProfile
$apkPath = 'app\build\outputs\apk\appRelease\debug\app-appRelease-debug.apk'
$apkTools = Join-Path $env:ANDROID_HOME 'build-tools\36.0.0'
& "$apkTools\apksigner.bat" verify --verbose --print-certs $apkPath
if ($LASTEXITCODE -ne 0) { throw 'APK 签名核验失败' }
Get-Content -LiteralPath 'app\build\outputs\apk\appRelease\debug\output-metadata.json' -Raw
& "$apkTools\aapt.exe" dump badging $apkPath
if ($LASTEXITCODE -ne 0) { throw 'APK manifest 核验失败' }
(Get-Item -LiteralPath $apkPath).Length
Get-FileHash -LiteralPath $apkPath -Algorithm SHA256
```

对照最终 APK 和同目录元数据，确认 variant 为 `appReleaseDebug`、applicationId 为 `com.ehviewer.manbo.debug`，核对 versionName、versionCode、四种 ABI、v1/v2 签名和上述固定证书。证书 SHA-256 用来比较签名身份，APK 文件 SHA-256 用来区分具体产物。记录最后一次组装文件的大小和 SHA-256，不能沿用中间产物或历史记录。

组装后生产代码、资源或构建输入再次改变时，重新组装并核验最终产物。仅补充说明无需重建。

## 持续集成和应用更新

- [GitHub 构建](../.github/workflows/build.yml) 和 [Fastlane 校验](../.github/workflows/fastlane.yml) 的 push、pull_request 分支条件均为 `BiLi_PC_Gamer`，另有手动触发入口。只向 `main` 提交不能据此认定已运行这两项检查。
- GitHub 构建使用 `./gradlew app:assembleDebug`。[Azure 配置](../azure-pipelines.yml) 的触发分支也是 `BiLi_PC_Gamer`，使用 `gradlew` 执行 `assembleDebug`，签名输入写作 `build/Ehviewer.apk`。运行前先核实 Wrapper 来源、实际产物路径和签名配置。CI 产物需要独立验签。
- [AppUpdater](../app/src/main/java/com/hippo/ehviewer/updater/AppUpdater.kt) 的冷启动和手动检查共用 [GitHub 最新正式发布接口](https://api.github.com/repos/meidorei/Ehviewer_manbo/releases/latest)。按 [GitHub 接口定义](https://docs.github.com/en/rest/releases/releases#get-the-latest-release)读取正式发布，忽略草稿和预发布。已发布的 v177 仍用 [feedauthor/update.json](../feedauthor/update.json)，当前源码不再读取旧清单或旧检查时间。
- 获准发布 Debug 时，标签使用 `v<versionCode>`，附件使用 `EhViewer-manbo-v<versionCode>-debug.apk`，如 `v177` 和 `EhViewer-manbo-v177-debug.apk`。将通用 APK 连同发布说明发布为 Latest。核对唯一同名附件的 `state=uploaded`、`browser_download_url`、字节数和 `digest=sha256:…`。接口响应上限为 1 MiB，APK 上限为 256 MiB。标签数字必须与实际 APK 的 versionCode 相等，且高于手机上的 versionCode 才能覆盖升级。
- [UpdateClient](../app/src/main/java/com/hippo/ehviewer/updater/UpdateClient.java) 使用独立 HTTPS 客户端。确认后下载到应用内部缓存的 `EhViewer/cache/updates/`，先核对大小、SHA-256，再核对包名、版本号和全部当前签名。校验通过后通过 FileProvider 向安装器授予该文件的临时只读权限。从[安装来源设置](https://developer.android.com/reference/android/content/pm/PackageManager#canRequestPackageInstalls())返回时重新核验文件。安装后下次检查清理已升级的缓存包和残留分片。
- 本机组装、发布附件和手机安装是独立步骤。发布前按[最终核验](#组装与-apk-核验)确认实际 APK，发布后检查最新正式发布接口及附件下载地址。首次使用自动更新需要先手动安装包含这项功能的包。

## Azure Pipelines 签名凭据

`azure-pipelines.yml` 的两个签名密码只引用 `$(AndroidSigningKeystorePassword)` 和 `$(AndroidSigningKeyPassword)`。使用这份流水线前，在 Azure Pipelines 的 Variables 中配置这两个变量，并启用 **Keep this value secret**。填入对应原签名的密码，不要写回 YAML、命令或日志。配置方式见 [Azure 秘密变量文档](https://learn.microsoft.com/en-us/azure/devops/pipelines/process/set-secret-variables?view=azure-devops)。

沿用原 `AndroidSigning@2` 任务、Secure Files 中的 `text.key` 引用及原 alias。私钥文件不进入仓库，需在 Azure 的 Secure Files 中提供并授权给流水线，参见[签名任务说明](https://learn.microsoft.com/en-us/azure/devops/pipelines/tasks/reference/android-signing-v2?view=azure-pipelines)。未配置秘密变量时不能完成 CI 签名。流水线需单独验证，不得跳过签名、更换证书、移除任务或隐藏失败。

## 本地隐私产物

手机数据库及其 WAL/journal、备份、书库清单、归组、预览、截图、设备日志和所有衍生产物只放在仓库根目录 `.private/<任务名>/<日期时间>/`。采集前将示例路径换成实际预期文件，逐个确认被忽略，并确认 `git ls-files` 无输出。

```powershell
git check-ignore -v -- '.private/example/20261214-120000/summary.json'
git ls-files -- .private
```

缺少忽略规则时先补齐并复查。发现已跟踪文件时停止写入并说明，不使用 `git add -f`。最少采集所需的单库和一致性关联文件，不删旁文件，不导出整个私有目录，不额外读取 Cookie、账号或搜索库。

`artifacts/` 与 `exports/` 也被忽略，但不接收隐私数据。真实数据不得提交、推送、上传、发布、混入技能包或 CI 附件。只报告必要路径、字段、数量和脱敏摘要。书库整理须按[项目技能](../.codex/skills/organize-ehviewer-v3/organize-ehviewer-skill-mega/SKILL.md)执行，写回前单独确认目标和备份，维护技能只用合成样本。

书库任务使用 `.private/ehviewer-organize/<任务日期时间>/`。工具会额外检查仓库路径的忽略和跟踪状态。索引和候选只留在内存，断点保留最新一份。每批结束清理本批无用中间文件，收尾按[清理流程](../.codex/skills/organize-ehviewer-v3/organize-ehviewer-skill-mega/references/tools.md#5-用完即清)预检并移除本次不再需要的生成物。保留还要交付的成果、续接所需文件、原库和备份。

## 样本与提交检查

- 测试优先使用合成数据。导入抓取的 HTML/JSON 前检查账号 ID、API key、Cookie、个人目录及页面内嵌数据。保留解析所需的类型、格式、长度与结构，例如详情样本的 `apiuid = 0` 和 20 位全零十六进制 `apikey`。核对现有断言及解析行为，不把随机生成的疑似真实凭据当作安全样本，也不联网验证原凭据是否有效。
- 脱敏只改需要处理的值，保留其他页面字段、代码行为、编码和换行。验证原值不再残留，并运行适用的样本或解析检查。区分公开字段名、合成值、默认 Debug 口令与真正凭据，不因关键词命中删除正常代码、第三方署名或许可证。
- 公开文档和纳入 Git 的 `AGENTS.md` 使用用户名、设备和仓库路径占位符或变量，不写入个人绝对路径、设备序列号或凭据。本机实际路径仅用于当前进程，不写回共享规范。
- 每次提交、推送或打包前，用 `git status --short`、`git diff --cached --name-only` 和 `git diff --cached` 检查实际候选和暂存内容。用 `git ls-files --others --exclude-standard` 检查未跟踪候选。检查时不得把匹配出的秘密原值直接打印到聊天或日志，内容核验优先在本地完成并输出脱敏结果。
- 检查范围包括文本、二进制签名容器、归档成员、截图、测试资源、历史补丁、CI 配置和文档。不能仅凭文件名、扩展名或 `.gitignore` 判断安全。手工打包时还需检查归档内的实际成员，防止误收被 Git 忽略的文件。
- 本地私钥、缓存、临时日志、无用空文件和生成的编译产物应排除提交，当前明确排除 `/test.key`、`/daogenerator/bin/`、`/123`。同时核对构建所需源码和工具输入没有被误排除，不为了清理而批量删除第三方库、Gradle Wrapper 或其他必需文件。
- 发现已确认的敏感内容时，先排除本次提交或发布并说明。根据已有授权脱敏或清理，保留其他代码和用户改动。未提交不等于已忽略。交付时说明仍未跟踪、被忽略和已脱敏提交的文件范围，不能声称工作区干净就等于没有本地隐私文件。
- 删除工作区文件、取消跟踪、断开远程连接都不会清除旧提交或远端副本。重写历史、强制推送、删除仓库或移除 `.git` 必须有用户明确授权，并说明影响范围。不得为方便清理擅自重建仓库。完成后按实际检查分别报告本地历史、远端和其他副本的处理状态。

## USB 覆盖安装

仅在当次真机操作已获授权时使用。安装前完成[最终 APK 核验](#组装与-apk-核验)。用已核实的 SDK 枚举设备，后续命令均带所选设备的 `-s` 参数。设备标识仅在本机使用，反馈中脱敏。

```powershell
$adbPath = Join-Path $buildSdk 'platform-tools\adb.exe'
& $adbPath devices -l
if ($LASTEXITCODE -ne 0) { throw '无法枚举设备' }
```

确认目标状态为 `device`，将占位符替换为本次指定并授权的设备。只查 Debug 包，核对升级前的包名、versionCode 和 versionName。

```powershell
$deviceSerial = '<当次已授权设备序列号>'
if ([string]::IsNullOrWhiteSpace($deviceSerial) -or $deviceSerial -match '[<>]') { throw '未指定设备' }
$debugPackage = 'com.ehviewer.manbo.debug'
& $adbPath -s $deviceSerial shell dumpsys package $debugPackage
if ($LASTEXITCODE -ne 0) { throw '设备或包信息读取失败' }
```

确认包名及目标无误、用户明确允许安装后，使用上文已核验的 `$apkPath` 保留数据覆盖。安装后重新核对包名和两个版本字段。

```powershell
& $adbPath -s $deviceSerial install -r $apkPath
if ($LASTEXITCODE -ne 0) { throw '安装失败，保留旧包并检查错误' }
& $adbPath -s $deviceSerial shell dumpsys package $debugPackage
if ($LASTEXITCODE -ne 0) { throw '安装后包信息读取失败' }
```

若本次还包括启动验证，按 [Manifest](../app/src/main/AndroidManifest.xml) 显式指定 Debug 包与启动 Activity，单独检查启动结果和前台界面。

```powershell
& $adbPath -s $deviceSerial shell am start -W -n 'com.ehviewer.manbo.debug/com.hippo.ehviewer.ui.splash.SplashActivity'
if ($LASTEXITCODE -ne 0) { throw 'Debug 启动命令失败' }
```

设备不可读、离线、未授权或系统拒绝安装时停止相应操作，记录脱敏错误，等待手机端处理。

出现 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` 时暂停安装，先检查 `USERPROFILE`、signingConfig、主机 keystore 和 APK 证书，恢复正确签名后再构建。不要操作正式版，不得卸载旧包绕过冲突。

编译、测试、APK 核验、安装和真机视觉验收分别报告。锁屏遮挡或 MIUI 对 `KEYCODE_WAKEUP` 返回 `INJECT_EVENTS` 权限错误时，记录验收限制，请用户解锁后再截图或验证，不能声称已通过。
