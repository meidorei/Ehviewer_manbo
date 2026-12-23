# 整理工具用法

只用本机已有的 Python 3 标准库。下文以 `python scripts/organize.py` 表示实际解释器和脚本绝对路径，Windows 可用 `py -B -X utf8`。终端输出为 UTF-8。脚本不联网、不操作手机、不提交或推送 Git。

## 0. 先准备隐私目录

先执行[隐私产物存放规则](../SKILL.md#隐私产物存放与交付)。在仓库根目录下选择本地、未共享且不同步的 `.private/ehviewer-organize/<任务日期时间>/`，将占位符替换为当次目录和实际预期文件，检查所有输入输出及必要旁文件。

```text
git check-ignore -- .private/ehviewer-organize/<任务日期时间>/raw/eh.db .private/ehviewer-organize/<任务日期时间>/run/catalog.json .private/ehviewer-organize/<任务日期时间>/run/progress.json .private/ehviewer-organize/<任务日期时间>/preview/review.html
git ls-files -- .private
```

前者应命中全部路径，后者必须无输出。命令行还会检查仓库路径、忽略与跟踪状态，拒绝链接和联接点。仓库外的位置、同步设置和浏览器保存路径仍需执行者核实。下面全部命令在当次私有目录中执行，每轮使用新的输出子目录。不要在项目根目录运行相对输出命令。

## 1. 导入标题

下列输入方式二选一。

```text
python scripts/organize.py catalog --db raw/eh.db --out run
python scripts/organize.py catalog --json titles.json --out run
```

数据库必须是一致性副本。工具在同一只读事务内检查完整性和读取 DOWNLOADS，仅生成书目，不再落地第二份 source.db。需要 GID 和至少一种标题字段。缺少 TIME 可以预览，不能写回。不要将应用导出的部分表当成可替换原库的完整备份。

JSON 可以是数组或含 `items` 的对象。条目使用正整数 `gid`、原题 `title`，可含 `titleJpn` 和 `originalPosition`。旧版 catalog 可直接读取，需独立断点或自动登记清理范围时可用 `--json` 导入新目录。

## 2. 候选与分批复核

### 查系列候选

```text
python scripts/organize.py candidates --catalog run/catalog.json
python scripts/organize.py candidates --catalog run/catalog.json --gid 101
python scripts/organize.py candidates --catalog run/catalog.json --title "青い庭"
python scripts/organize.py candidates --catalog run/catalog.json --author "作者甲"
python scripts/organize.py candidates --catalog run/catalog.json --circle "社团甲"
```

每次在内存里建立倒排索引。无筛选时每个多本候选集合只显示一条代表记录、其他成员数量和至多 3 个样例 GID。`broadMatch` 表示超过 40 本，先按作者与社团缩小范围。`--gid` 展开该书的其他候选，`reasons` 中 `title` 表示题名主干相符，`alias` 表示经别名关联，`author`、`circle` 表示署名线索相符，对应的 `Conflict` 表示存在冲突。署名相同本身不生成系列。不要把样例当成全体或按命中结果直接合并。

从原题和日文题的 `[社团 (作者)]` 或 `[作者]` 尝试提取署名。按全半角、大小写、假名、标点、常见卷章后缀等生成检索键。同一本的双标题和用空格加竖线分开的译题可连接别名。通用标题可能把无关作品连在一起，缺署名或仅有意译也可能漏检。检索键不覆盖原题，不提供章号结论。

有已核实的别名时，可给 `candidates` 和 `titles` 同时加 `--aliases aliases.json`。只填本地已知的等价写法，每组至少两个名称，以下为合成示例。

```json
{
  "titles": [["青い庭", "蓝色庭院", "Aoi Niwa", "Blue Garden"]],
  "authors": [["作者甲", "Author A"]],
  "circles": [["社团甲", "Circle A"]]
}
```

### 逐批保存和恢复

```text
python scripts/organize.py titles --catalog run/catalog.json --progress
python scripts/organize.py titles --catalog run/catalog.json --progress --reviewed <当前批次batchId> --groups batch.json
```

第一条用于开始或中断后恢复。第二条只在**实际读完该批后**执行，自动保存并返回下一页。判断没变化时省略 `--groups`。可用 `--groups -` 从 UTF-8 标准输入接收决定，减少中间文件。勿把真实书目写入命令历史。不要并行提交同一进度。

- 每页包含 `totalCount`、`matchedCount`、`items`、`offset` 和 `nextOffset`，默认至多 40 条和 6000 字符。`--limit` 范围 1–100，`--max-chars` 范围 1000–12000。单条超预算时按提示核对 GID，可提高字符预算后恢复，切勿截断判断或跳过。
- 在进度模式下只按 `batchId` 签收。即使 `nextOffset` 已是 null，仍需提交最后一批。收到 `batchId: null` 且条目为空才表示该范围已完成。单纯展示、过期批次和校验失败不推进。意外中断或下一页报错时，先用第一条命令复查当前偏移。
- 唯一的 `run/progress.json` 原子保存已读区间 `[0, reviewedCount)`、下一偏移、输入指纹、筛选、分组与疑点。保持清单顺序、旧清单、别名和筛选不变。指纹不匹配或进度损坏时保留现场核对，新输入另开目录。不要手改进度或按页号猜测已读范围。
- `--groups` 传入的 `series` 是完整分组快照。只改少量系列时用 `updateSeries` 代替 `series`，按唯一系列名新增或替换，列全该系列成员，保留未提到的系列。重名先加作者消歧。可附 `"questions": ["待复核项"]` 整体更新疑点，省略则沿用原记录。提交成功后清理本批自行创建且不再需要的 batch.json。
- 临时查找可另用不带 `--progress` 的 `titles --catalog run/catalog.json --query "Aoi Niwa"`，按 GID 和双标题做字面子串搜索。普通查询和候选查看按 `--offset` 跟随返回的 `nextOffset`，不影响断点。
- 有可信旧判断时可用 `titles --catalog run/catalog.json --previous old/catalog.json` 查新增或改题项。另核对移除项、以前未读条目和关联成员。完成筛选或增量不代表读完全库。需要复用判断时把已核实的新旧决定合成完整 groups.json，再构建预览。

### 分组格式

以下完整快照只列要归组或调整的条目。未列出的 GID 保持独立，仍须逐本判断。单批增量用相同的成员格式。

```json
{
  "series": [
    {
      "name": "蓝色庭院（作者甲）",
      "note": "原题的日文、英文和罗马音指向同一作品，作者一致。",
      "members": [
        {"gid": 101, "order": 1},
        {"gid": 205, "order": 2},
        308,
        {"gid": 410, "category": "extra", "branch": "后日谈"},
        {"gid": 512, "category": "collection", "order": 1, "end": 2}
      ]
    }
  ]
}
```

以上 GID 和系列为格式示例。`members` 中可直接写 GID。明确顺序时才写 `order`，真实第 0 章可用 0。`sortOrder` 优先于 `order` 排序，不显示成章号。已知是前作但未编号的本可设 `sortOrder: 1`，保持 `order` 为空。未知位置保留当前相对位置。`end` 是合集范围结束位置。`category` 可用 main/extra/collection/remaster/other，默认 main。`branch` 默认 main。备注简述合并理由或疑点。

同名不同作者用带作者的系列名。同系列多语言版本各保留一个 GID。重复分配或未知 GID 会报错。

## 3. 生成与查看

```text
python scripts/organize.py build --catalog run/catalog.json --groups run/progress.json --out preview
```

只接受已完成全库复核的断点。已有单独整理好的完整分组时可改用 `--groups groups.json`。构建时校验 GID 全量保留、原题、编号与系列名称，生成 `order.json` 和 `review.html`。修改[固定模板](../assets/review.html)后须重新生成到新目录。模板保留各一个 @@STATIC@@ 和 @@DATA@@，分别放前 50 本的无脚本预览和安全转义后的完整 JSON。

网页离线运行，默认每页 50 本，可选择 25、50、100 本或跳转页码。搜索与筛选面向整库。“选择本页”只增加本页选择，跨页保留勾选。“清空全部选择”也会清除其他页。可合并、独立保留、修改编号、按完整顺序上下移动，最多撤销最近 20 次编辑。需要细调类别和分支时用完整分组文件重新生成。

离开前可手动保存 draft.json 并在下次导入。网页草稿与智能体的 progress.json 分开。勾选一次“确认整个分类与顺序”后导出 confirmed.json，筛选和分页都不会裁减导出结果。保存时指定本次私有目录。浏览器不支持文件选择器时，先确认会询问下载位置，否则取消导出。页面不操作手机。

## 4. 确认后生成数据库排序副本

用户明确确认要把该结果写回指定应用后，获取手机的最新完整一致性副本，再执行以下命令。

```text
python scripts/organize.py apply --db fresh.db --catalog run/catalog.json --order confirmed.json --out writeback
```

工具生成 `backup.db`、`sorted.db` 和成功时的 `report.json`。仅改 DOWNLOADS.TIME，原创建时间会被替换，首条取当前毫秒时间，其后每条递减一秒。核对 GID、题名、其他表和字段、SQLite 完整性及 TIME DESC 实际顺序。失败留下的副本不能用于手机。

按项目要求核对设备与包名，先备份手机原库。校验通过后再替换目标应用的数据库，回读核对。

```text
python scripts/organize.py verify --db readback.db --expected writeback/sorted.db
```

启动应用后再次回读核对实际状态。应用自行更新了数据时要查明差异。遇到 WAL/journal 等文件时须取得一致性快照，不能只复制主库并删除旁文件。无法取得时只处理已有清单，暂停写回。

## 5. 用完即清

- 中间索引与候选随进程退出释放。只保存最新断点，正常写入失败会清除本次临时文件。被强制终止时检查当次目录中残留的 `.ehviewer-*.tmp`，核实归属和有效断点后只清理本次无用临时文件。
- `catalog` 和 `build` 各在输出子目录写入 `.ehviewer-generated.json`，仅登记工具生成的文件名与摘要。清单要保留到排序和核验不再需要它时。预览仍供用户查看或调整时不要清理。
- 每个子目录先预检。确认属于本次已结束的工作、无需续接或复用、交付物已另行保留且符合清理授权时，及时执行对应的 `--finish`。示例中两组命令独立使用。

```text
python scripts/organize.py cleanup --dir run
python scripts/organize.py cleanup --dir run --finish
python scripts/organize.py cleanup --dir preview
python scripts/organize.py cleanup --dir preview --finish
```

清理仅涉及登记的 catalog.json 与对应的已完成 progress.json，或登记的 order.json 和 review.html，以及该目录的登记文件。未完成、内容异常或校验失败时停止。不会递归清目录，不碰其他文件、原库、备份或手机。浏览器草稿、确认结果、输入文件及其他未登记文件须另核实归属和用途，仅清理本次自建且授权内已无用的临时文件。不要按时间、扩展名或全库路径批量删除。

收尾复查 `git ls-files -- .private`、`git status --short` 及暂存文件，报告清理范围和仍需保留的产物。不提交、推送或上传数据。忽略和本地删除均不能清除历史或远端副本。
