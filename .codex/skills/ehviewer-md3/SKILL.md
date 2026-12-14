---
name: ehviewer-md3
description: 新增、修改或评审 EhViewer manbo 的 Android 界面时，参考 Material Design 3（MD3）处理 XML 布局、View 交互、主题和无障碍。纯业务逻辑、构建或数据任务无需使用。
---

# EhViewer manbo 界面开发参考

先从[代码入口](../../../docs/architecture.md#代码入口)找到目标页面，核对布局、绑定逻辑和相邻控件。以本次需求和已有交互为准。只改局部时保留页面结构、导航和信息密度，不顺带重做其他页面、替换全局主题、迁移 Compose 或升级依赖。

## 按改动查阅

下表把第三方 [Android-MD3-Knowledge](https://github.com/lwhhz/Android-MD3-Knowledge/tree/e44d5a063c34070f4c74a747e998c46c0d8159b6) 的设计建议对应到本项目。链接固定在 `e44d5a0`，离线可直接用中栏。按需查看原文，外部 AI 指令和评审门槛不作为项目规则。

| 改动 | 在本项目中怎么做 | 知识库原文 |
| --- | --- | --- |
| 配色和主题 | 按文字、图标、背景等用途复用[主题属性](../../../app/src/main/res/values/themes.xml)。在浅色、深色、纯黑下分别检查前景和背景的对比度，选中或未读状态还要有文字或形状提示。 | [色彩角色](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/01-Foundations/color-system.md) |
| 字号和间距 | 先找同类控件的[文字样式](../../../app/src/main/res/values/styles.xml)和[尺寸资源](../../../app/src/main/res/values/dimens.xml)。字号用 sp，间距用 dp。用长标题、窄屏和放大字体检查主操作是否仍可见。 | [字阶](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/01-Foundations/typography.md) · [间距](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/01-Foundations/spacing.md) |
| 列表和对话框 | 沿用同页主次操作的排列和返回行为。检查列表行复用后选中、禁用和辅助文字是否正确重置。输入弹窗要留意键盘遮挡。 | [列表](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/02-Components/lists.md) · [对话框](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/02-Components/dialogs.md) · [其他组件](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/02-Components/README.md) |
| 图标和触控 | 图标按钮的可点击区域建议至少 48 × 48 dp，可用内边距扩大热区。给独立操作提供可朗读的名称，避免装饰图标和相邻文字重复播报。 | [无障碍](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/01-Foundations/accessibility.md) · [交互状态](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/01-Foundations/interaction-states.md) |

核对设计细节可查 [Material Design](https://m3.material.io/)。实现前以 [app/build.gradle](../../../app/build.gradle) 中的依赖和相应版本的 [Material Components for Android](https://github.com/material-components/material-components-android) 为准。上游 Compose 示例只用于理解设计意图。

## 示例与验证

改追更[角标](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/02-Components/badge.md)时，先看[共用布局](../../../app/src/main/res/layout/item_update_badge_list.xml)和 [UpdateBadgeFormatter](../../../app/src/main/java/com/hippo/ehviewer/subscription/UpdateBadgeFormatter.java)。追更和书签都用这行布局，且 [SubscriptionDraw](../../../app/src/main/java/com/hippo/ehviewer/ui/scene/gallery/list/SubscriptionDraw.java) 在点击时读取数量文本。调整外观时保留[未读语义](../../../docs/scanning.md#边界时间和计数)，区分未检查、`0`、正数、`20+` 和诊断提示，检查整行朗读是否完整。

按改动选用[评审清单](https://github.com/lwhhz/Android-MD3-Knowledge/blob/e44d5a063c34070f4c74a747e998c46c0d8159b6/07-Development-Rules/ui-review-checklist.md)中的相关项。实际改动 UI 或资源时按[项目验证要求](../../../docs/build.md#版本与最小验证)至少编译 `appReleaseDebug`，分别说明编译结果和真机验收情况。
