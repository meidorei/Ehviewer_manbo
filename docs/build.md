# 开发、构建与验证

[文档索引](README.md) · [架构与数据](architecture.md) · [变更记录](../说明.md)

本机默认只使用 `appReleaseDebug`，包名为 `com.ehviewer.manbo.debug`。以下命令在仓库根目录的 PowerShell 中执行。共享的 [AGENTS.md](../AGENTS.md) 已纳入 Git。路径按当前电脑核实，执行前须替换示例占位符并预检；不固定用户名、盘符或 JDK 厂商目录。

## 构建参数

以 [app/build.gradle](../app/build.gradle)、[build.gradle](../build.gradle) 和 [Gradle Wrapper 配置](../gradle/wrapper/gradle-wrapper.properties) 为准。

| 项目 | 2026-12-05 源码值 |
| --- | --- |
| Gradle / Android Gradle Plugin | 9.5.0 / 9.3.1 |
| Kotlin Android / Parcelize | 2.2.10 / 2.1.0 |
| Java / Kotlin JVM target | 21 / 21 |
| compileSdk / targetSdk / minSdk | 35 / 30 / 23 |
| NDK | 30.0.15729638 |
| ABI | armeabi-v7a、arm64-v8a、x86、x86_64 |
| namespace | `com.hippo.ehviewer` |
| Debug applicationId | `com.ehviewer.manbo.debug` |
| versionName / Debug versionCode | 175 / 175 |
| Release applicationId / versionCode | `com.ehviewer.manbo` / 112（仅配置参考） |
| GreenDAO schema | 17 |

2026-12-05 已离线组装 Debug v175，固定输出 `app/build/outputs/apk/appRelease/debug/app-appRelease-debug.apk`。最终包为 33,341,894 字节，SHA-256 为 `7a213cf2b92e1b4427fd7855ea0295c048d06769248584ca097e0e62cf74b45c`。包名、版本、四种 ABI 及固定证书的 v1/v2 签名核验通过。[当次测试与装机记录](../说明.md#2026-12-05-整合上游-2029-与-debug-v175)

2026-12-05 已离线组装和核验 Debug v174，并从 v173 覆盖安装到手机。固定输出 `app/build/outputs/apk/appRelease/debug/app-appRelease-debug.apk` 为 33,258,624 字节，SHA-256 为 `f39a2fc552eefe53db42d5bf69add5d41aa7486b692ef0be811e1c1f3f031261`。[本次验证记录](../说明.md#2026-12-05-修复追更计数与扫描基线)

2026-12-04 使用本机缓存离线组装了 Debug v173。固定输出 `app/build/outputs/apk/appRelease/debug/app-appRelease-debug.apk` 为 33,242,174 字节，SHA-256 为 `3a42c38aac0c3bec5ab132621a294a57945be3505169acf5e4b820b071593f67`。APK Manifest 与元数据均为 173 / 173，四种 ABI 和固定证书的 v1、v2 签名已核验。[当次记录](../说明.md#2026-12-04-发布-debug-v173)

2026-11-30 已离线组装并核验 Debug v172，包含追更汇总补存旧未读和作者追更分割线修复。固定输出 `app/build/outputs/apk/appRelease/debug/app-appRelease-debug.apk` 为 33,241,815 字节，SHA-256 为 `f10d4c53273f553cc3ae6a3952e8b744e00624b078ea86d9556d65d7f2587656`。APK 包名、版本、四种 ABI 和固定证书的 v1/v2 签名均核验通过。[当次记录](../说明.md#2026-11-30-构建-debug-v172)

2026-11-18 已用 Gradle 9.5.0 完成 `appReleaseDebug` v171 构建和四种 ABI 原生编译。固定输出 `app/build/outputs/apk/appRelease/debug/app-appRelease-debug.apk` 为 33,241,056 字节，SHA-256 为 `d2386dab654269ff72c7ec10c9e535919aef1c20d000b1ac12d51594451336a9`。APK 与元数据中的包名、版本及固定证书的 v1/v2 签名均通过核验。当次未运行单元测试、未安装手机。[当次记录](../说明.md#2026-11-18-在新环境构建-debug-v171)

2026-11-11：完成追更计数、分割线、页面来源、归档导入和备份目录映射修复；固定 JDK/SDK 离线 Java/Kotlin 编译通过。当次相关单元测试 57 份 XML 共 398 项：396 通过、0 失败、0 错误、2 项既有旧 Robolectric schema 测试跳过。SQLite 回放 26 项通过，包含新加的真实 DAO 目录映射 SQL 回放。未组装或安装 APK，版本保持 170、schema 保持 15；未做真机视觉、SAF、实际进程重启及联网验收。下方历史 APK 不包含本轮修改。

2026-11-10 源码新增追更更新页并升级数据库至 schema 15。`appReleaseDebug` Java/Kotlin 离线编译通过，当次 33 份测试 XML 共 244 项：242 通过、0 失败、0 错误、2 项既有旧 Robolectric schema 测试跳过；SQLite 生产 SQL、迁移与重置回放共 23 项通过。本轮不组装或安装 APK，未做真机视觉和联网交互验收，应用版本保持 170。以下 v170 APK 记录为此前产物，不包含新页面。

2026-11-09：已离线组装 v170，Java/Kotlin 和四种 ABI 原生编译成功。39 份测试 XML 共 278 项，276 通过、0 失败、0 错误、2 跳过（既有旧 Robolectric schema 测试）。APK 与元数据包名/版本、固定证书 v1/v2 签名核验通过。固定输出为 `app/build/outputs/apk/appRelease/debug/app-appRelease-debug.apk`，大小 33,201,377 字节，SHA-256 `aa331849372a4dc80f27cf811cd5960ba24bd38d91b41560c03086e5321bdd01`。本次未安装手机，未做真机恢复及联网验收。详见[当次记录](../说明.md)。

其他环境需要自行提供对应 JDK、SDK、NDK 与依赖访问条件，未在本次任务中验证 Linux 构建。Google Services/Crashlytics 插件仅在 `app/google-services.json` 存在时应用，Firebase 依赖仍在构建文件中声明，不能仅凭缺少该文件承诺所有构建均禁用分析功能。

## 先检查环境和签名

先只读检查本机已有的 JDK 21、Android SDK 和主机用户目录。现有 `JAVA_HOME`、`ANDROID_HOME`、`USERPROFILE`、`local.properties` 以及 `Join-Path $env:LOCALAPPDATA 'Android\Sdk'` 等常见位置只能作为候选，必须核实后使用。将下例三个占位符替换为本机实际绝对路径，不要使用临时沙箱账户；这里只设置当前命令进程的环境变量，不安装工具或修改持久配置。新电脑若要覆盖已有 Debug 应用，须经用户授权单独安全迁移原 Debug keystore，并通过下方证书核验；私钥不得提交 Git。 同一任务内主机、账户及工具链未变时，可复用已核实的路径。环境变化、核验失败或路径不可用时重新探测，不切换到未验证的 Java 版本。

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
& "$buildJdk\bin\keytool.exe" -list -v -keystore $debugKey -storepass android -alias androiddebugkey
if ($LASTEXITCODE -ne 0) { throw 'Debug keystore 核验失败' }
```

每次组装前使用上述 JDK 的 `keytool.exe` 检查主机签名。证书 SHA-256 应与下列固定值一致，比较时忽略大小写和冒号。

```text
af169dcf1d3e44c326b55a1c631c371d3adfe06b8bed34839f03a89cf1f1e9df
```

同时确认 `app/build.gradle` 的 Debug signingConfig 仍通过 `USERPROFILE` 绑定主机 `.android/debug.keystore`。alias 为 `androiddebugkey`，store/key password 均为 `android`。摘要、alias 或密码不符时停止，不生成或替换 keystore。 缺少签名文件同样停止。禁止使用或复制临时用户的 keystore。自动生成的签名不可作为替代。未经明确授权，不新建、替换、删除、移动、复制或重新生成主机 keystore 及本地 `test.key`。

Codex 沙箱的 Java home 可能指向临时用户，其自动生成的 Debug key 不能用于覆盖主机现有 Debug 应用。若当前沙箱限制工作区外 SDK 访问，Gradle 编译、测试和组装从第一次调用就申请沙箱外执行权限，避免读取 SDK 文件时遇到 AccessDeniedException；非沙箱环境按现有权限运行。

每次 Gradle 检查、编译、测试或组装前，确认 JDK 和 SDK 仍可用，并在实际命令进程显式设置上述环境。用已核实的 Java 启动 Wrapper，保留 `--no-daemon --no-problems-report --max-workers=1`，不先裸跑 `gradlew.bat`。环境不全先只读探测并说明缺失项。若需要安装、下载依赖、创建环境或其他环境变更，先说明版本、用途和替代方案、来源和命令、各项绝对路径、位置能否调整、权限与影响及撤销方法，等用户明确同意后执行。

历史构建使用过 Platform 35、Build Tools 36.0.0、NDK 30.0.15729638 和 CMake 3.22.1。AGP 曾在首次构建时自动补装 Platform-Tools 37.0.1。以当前工程和本机已有组件为准，执行前核对 SDK 组件、Gradle 分发及依赖缓存，可能自动下载的部分也须事先获批。

缓存齐全时可追加 `--offline`。分发缺失时 Wrapper 仍可能下载 Gradle。正常构建可能超过 60 秒，异步等待同一进程完成，不因短超时重复启动或再次升版。CI 的 `assembleDebug` 不改变本机变体和签名要求。

## 版本与最小验证

修改前运行 `git status --short` 和针对性 `git diff`，保留已有改动。每个需要新 APK 的任务在签名预检完成后、首次构建前，将 Debug versionCode 递增一次并同步 versionName。失败重试不再递增。

Debug versionCode 来自 `applicationVariants` 中的 `output.versionCodeOverride`；同步更新 README、说明、本页版本信息和产物记录；根 AGENTS 不再维护版本表。只有文档调整不需递增或构建 APK。仅编译或测试也不因验证动作递增版本；若之后决定产出新 APK，在组装前补齐签名预检与该任务的一次版本递增。

完成上面的环境设置后，按改动范围选择任务：

```powershell
& "$buildJdk\bin\java.exe" -classpath gradle\wrapper\gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:compileAppReleaseDebugJavaWithJavac --no-daemon --no-problems-report --max-workers=1
if ($LASTEXITCODE -ne 0) { throw '编译失败' }
```

单元测试任务为 `:app:testAppReleaseDebugUnitTest`，可使用 `--tests` 限定相关类。更新策略优先纯 Java 测试；解析修改需运行样本，数据库修改需运行 schema 和迁移相关测试。旧 `:daogenerator:executeDaoGenerator` 使用 schema 6，生成前会删除 DAO 目录，而应用已为 schema 17。不能直接执行，确需生成时先核对迁移与全部定制并取得用户明确授权。

测试后汇总实际 XML：

```powershell
$totals = @{ tests = 0; failures = 0; errors = 0; skipped = 0 }
$reports = @(Get-ChildItem -LiteralPath 'app/build/test-results/testAppReleaseDebugUnitTest' -Filter 'TEST-*.xml')
if ($reports.Count -eq 0) { throw '没有测试 XML，不能声明测试通过' }
foreach ($report in $reports) {
    [xml]$testXml = Get-Content -LiteralPath $report.FullName -Raw
    foreach ($metric in @('tests', 'failures', 'errors', 'skipped')) {
        $totals[$metric] += [int]$testXml.testsuite.GetAttribute($metric)
    }
}
$totals
```

确认文件来自本次运行，不能混入旧筛选任务的残留报告。旧 Robolectric 4.2.1 有 Java 21/targetSdk 兼容限制，初始化失败不代表测试主体执行；历史结果见[变更记录](../说明.md)。 遇到 `huh? java 11, need help!` 或 `Package targetSdkVersion=30 > maxSdkVersion=28` 等错误时，先核对运行环境和实际执行范围。

## 组装与 APK 核验

签名预检及版本同步完成后：

```powershell
& "$buildJdk\bin\java.exe" -classpath gradle\wrapper\gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleAppReleaseDebug --no-daemon --no-problems-report --max-workers=1
if ($LASTEXITCODE -ne 0) { throw 'APK 组装失败' }
```

固定输出为 `app/build/outputs/apk/appRelease/debug/app-appRelease-debug.apk`；元数据为同目录 `output-metadata.json`。

```powershell
$env:JAVA_HOME = $buildJdk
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

对照最终 APK 和同目录元数据，确认 variant 为 `appReleaseDebug`、applicationId 为 `com.ehviewer.manbo.debug`，核对 versionName、versionCode、v1/v2 签名和上述固定证书。记录最后一次组装文件的大小和 SHA-256，不能沿用中间产物或历史记录。

组装后生产代码、资源或构建输入再次改变时，重新组装并核验最终产物；仅补充说明无需重建。

## Azure Pipelines 签名凭据

`azure-pipelines.yml` 的两个签名密码只引用 `$(AndroidSigningKeystorePassword)` 和 `$(AndroidSigningKeyPassword)`。使用这份流水线前，在 Azure Pipelines 的 Variables 中配置这两个变量，并启用 **Keep this value secret**；填入对应原签名的密码，不要写回 YAML、命令或日志。配置方式见 [Azure 秘密变量文档](https://learn.microsoft.com/en-us/azure/devops/pipelines/process/set-secret-variables?view=azure-devops)。

沿用原 `AndroidSigning@2` 任务、Secure Files 中的 `text.key` 引用及原 alias；私钥文件不进入仓库，需在 Azure 的 Secure Files 中提供并授权给流水线，参见[签名任务说明](https://learn.microsoft.com/en-us/azure/devops/pipelines/tasks/reference/android-signing-v2?view=azure-pipelines)。本次仅移除硬编码密码，不调整现有触发分支、构建任务、APK 路径或签名方式；未配置秘密变量时不能完成 CI 签名。本机固定 Debug keystore 和构建流程不受影响，Azure 流水线需要另行实际运行验证。 不得通过跳过签名、更换证书、移除任务或隐藏失败来声称验证成功。

## 本地隐私产物

手机数据库、WAL/journal、Cookie、SharedPreferences、搜索记录、书库清单、带实际数据的预览、截图和设备日志仅存放于仓库根目录 `.private/<任务名>/<日期时间>/`（即 `<仓库根目录>\.private\`），不得提交或上传。采集前用 `git check-ignore` 核实预期文件被忽略，并用 `git ls-files -- .private` 确认没有已跟踪文件；不得用 `git add -f` 绕过。优先只采集所需的单库及一致性关联文件，不为普通验证导出整个应用私有目录。

`artifacts/`、`exports/` 也已加入忽略规则，用于阻止继续误收录任务输出；已有公开构建记录和 APK 可保留，但不得向其中新增隐私数据。提交、打包与发布前检查实际文件清单，忽略规则不能防止手工 ZIP 打包或强制添加。测试使用合成数据，公开验证摘要不得包含设备序列号、账号、Cookie 或实际书库。添加忽略规则和删除工作区文件都不能清除 Git 历史及远端副本，历史清理与推送须单独授权。

## 样本与提交检查

- 测试优先使用合成数据。导入抓取的 HTML/JSON 前检查账号 ID、API key、Cookie、个人目录及页面内嵌数据；保留解析所需的类型、格式、长度与结构，例如详情样本的 `apiuid = 0` 和 20 位全零十六进制 `apikey`。核对现有断言及解析行为，不把随机生成的疑似真实凭据当作安全样本，也不联网验证原凭据是否有效。
- 脱敏只改需要处理的值，保留其他页面字段、代码行为、编码和换行；验证原值不再残留，并运行适用的样本或解析检查。区分公开字段名、合成值、默认 Debug 口令与真正凭据，不因关键词命中删除正常代码、第三方署名或许可证。
- 公开文档和纳入 Git 的 `AGENTS.md` 使用用户名、设备和仓库路径占位符或变量，不写入个人绝对路径、设备序列号或凭据；本机实际路径仅用于当前进程，不写回共享规范。

- 每次提交、推送或打包前，用下列命令检查实际候选和暂存内容。`git status --short`、`git diff --cached --name-only`、`git diff --cached`；首次提交还需用 `git ls-files --others --exclude-standard` 检查未跟踪候选。检查时不得把匹配出的秘密原值直接打印到聊天或日志，内容核验优先在本地完成并输出脱敏结果。
- 检查范围包括文本、二进制签名容器、归档成员、截图、测试资源、历史补丁、CI 配置和文档；不能仅凭文件名、扩展名或 `.gitignore` 判断安全。手工打包不自动遵守 Git 忽略规则，必须另外核对实际打包清单。
- 本地私钥、缓存、临时日志、无用空文件和生成的编译产物应排除提交，当前明确排除 `/test.key`、`/daogenerator/bin/`、`/123`。同时核对构建所需源码和工具输入没有被误排除，不为了清理而批量删除第三方库、Gradle Wrapper 或其他必需文件。
- 发现已确认的敏感内容时，先排除本次提交或发布并说明；根据已有授权脱敏或清理，保留其他代码和用户改动。未提交不等于已忽略；交付时说明仍未跟踪、被忽略和已脱敏提交的文件范围，不能声称工作区干净就等于没有本地隐私文件。
- 删除工作区文件、取消跟踪、断开远程连接都不会清除旧提交或远端副本。重写历史、强制推送、删除仓库或移除 `.git` 必须有用户明确授权，并说明影响范围；不得为方便清理擅自重建仓库。完成后按实际检查分别报告本地历史、远端和其他副本的处理状态。

## USB 覆盖安装

先完成 APK 核验，再枚举设备：

```powershell
$adbPath = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
& $adbPath devices -l
```

从当次输出选择已授权设备，将下例设备占位符替换为实际序列号：

```powershell
$deviceSerial = '<当次已授权设备序列号>'
& $adbPath -s $deviceSerial shell dumpsys package com.ehviewer.manbo.debug
& $adbPath -s $deviceSerial install -r $apkPath
if ($LASTEXITCODE -ne 0) { throw '安装失败，保留旧包并检查错误' }
& $adbPath -s $deviceSerial shell dumpsys package com.ehviewer.manbo.debug
```

安装前后用 `dumpsys package` 核对 applicationId、versionCode 和 versionName。应用启动须显式指定 Debug 包。设备不可读、离线、未授权或系统拒绝安装时，记录具体错误，请用户处理手机端授权。

出现 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` 时暂停安装，先检查 `USERPROFILE`、signingConfig、主机 keystore 和 APK 证书，恢复正确签名后再构建。不要操作正式版，不得卸载旧包绕过冲突。

编译、测试、APK 核验、安装和真机视觉验收分别报告。锁屏遮挡或 MIUI 对 `KEYCODE_WAKEUP` 返回 `INJECT_EVENTS` 权限错误时，记录验收限制，请用户解锁后再截图或验证，不能声称已通过。
