# To-Do List 任务清单管理系统（EasyToDo v2.4）

> Java 语言程序设计期末课程设计 · 纯 JDK 标准库（Java 8+）· Swing 桌面端 · 运行时零第三方依赖

EasyToDo 是一个每天可以放心使用的本地待办工具：任务数据只保存在自己的电脑里，
每次操作都会发出带前后内容的事件，支持撤销/重做、回收站、自动迁移与自动备份。
它在 v1 课程设计的基础上补全了可测试内核，并加入今日聚焦、四象限、趋势统计、
深色主题、标签/子任务/重复任务、一句话中文录入与专注计时。v2.3 增加了离线任务管家
Agent：把一句整理指令变成可确认的计划，再通过批量内核执行。v2.4 增加高级重复规则
（每 N 天/周/月/年、星期与重复截止日期）和提醒 2.0（提前提醒、稍后提醒、跨重启去重）。

## 功能概览

| 领域 | 能力 |
|---|---|
| 任务 | 新增、编辑、完成/撤销、软删除、回收站恢复/彻底删除/清空、子任务进度、多选批量操作 |
| 组织 | 分类、标签（可筛选、可搜索）、截止时刻、优先级、预计耗时、高级重复规则 |
| 视图 | 全部、待办、已完成、分类、今日聚焦（可解释评分）、四象限、回收站 |
| 统计 | 总数/完成/待办/逾期指标、完成率圆环、分类与优先级分布、最近 7 天完成趋势 |
| 可靠 | v3 JSON、v1/v2 自动迁移、迁移前/每日/手动备份、启动损坏恢复、JSON 导入导出、原子替换 |
| 智能 | 一句话规则解析、离线任务管家 Agent（计划→确认→执行）、今日优先评分、专注计时 |
| 体验 | 深色主题、快捷键、撤销删除提示条、提前/稍后提醒、批量选择与一条撤销 |

## 快速开始

要求：JDK 8 或更高版本、Maven 3.9+。运行时不需要 Maven，也无需任何第三方 jar。

```bash
# 编译 + 跑全部 JUnit 5 测试 + 打包
mvn verify

# 可执行 jar
java -jar target/easytodo-2.4.0.jar
```

也可以双击 `编译运行.command`（macOS/Linux）或 `编译运行.bat`（Windows）；
脚本会自动调用 `mvn -q package`。开发时单独跑测试：`mvn test`。

数据默认写入 `用户主目录/.easytodo/tasks.json`；备份在同目录 `backups/`；
提醒状态在同目录 `reminder-state.json`（不参与任务数据备份）。
首次运行没有文件时是空列表。

## 一句话录入

主窗口顶部有快捷输入条，输入后按回车或点“添加”。例如：

```text
明天下午3点 复习高数 #学习 #考试 高优先级
后天 8:30 交报告 @工作 低优先级 预计45分钟
每天 喝水 #健康 !15分钟
```

支持的规则：

- 日期：`今天/明天/后天/大后天`、`3天后`、`12月26日`、`2026-12-26`；
- 时刻：`上午/中午/下午/傍晚/晚上/夜里` + `H点`/`H点M分`/`半`，或 `HH:mm`；
  `晚上12点` / `24点` 表示次日 00:00；非法小时（如 `25点`、`123:45`）不会被猜成别的时间；
- 只有日期无时刻取当天 23:59；只有时刻且今天已过，则取明天；
- 优先级：`高优先级/中优先级/低优先级`；
- 标签：`#学习`（自动去重、转小写；`#` 前需为空白或标点，`C#语言` 不会被拆成标签）；
  分类：`@工作`（只识别工作/学习/生活/其他）；
- 预计耗时：`!45分钟`、`预计45分钟`、`耗时45min`；
- 重复：`每天/每日/每周/每月/每年`；只有重复词时首次截止为今天 23:59；
  更细的间隔、星期与截止日期在编辑任务对话框里设置；
- 其余文字保留为标题，统一交给 TaskValidator 做长度等校验。

## 今日、四象限与提醒

- **今日聚焦**：未完成、未删除、截止日期不晚于今天的任务。评分：高/中/低优先级
  30/18/8 分；已逾期 +50，今天稍后到期 +35（互斥）；预计 1–15 分钟 +5、16–30 分钟 +2；
  同分按截止时刻、优先级、创建时间、id 排序。鼠标悬停卡片可看具体任务详情。
- **四象限**：重要 = 高优先级；紧急 = 未完成且截止日期不晚于今天。
  已完成和已删除任务不会出现。
- **到期/提前提醒**：为任务设置「提前提醒 N 分钟」（0–10080，0 表示到期时）。到达
  `dueAt - N 分钟` 后弹出非模态任务提醒；同一任务、同一截止时刻、同一提前量的组合
  只提醒一次，状态保存在 `~/.easytodo/reminder-state.json`，**重启后仍然去重**。
  弹窗提供「10 分钟后提醒」「1 小时后提醒」「知道了」；稍后提醒跨重启保留。
  修改截止时刻或提前量会生成新的去重键并重新提醒。UI 每 30 秒检查一次。
- **重复任务**：完成后最多生成一个后继任务，先推进一个周期并在必要时继续推进到未来；
  支持每 N 天/周/月/年、每周指定星期、重复截止日期（含当天）；子任务状态重置，
  同一父任务已有后继时不会重复生成；撤销完成会连同后继一起撤销。
- **回收站**：删除是软删除。删除后会显示 5 秒撤销提示条；回收站里可以恢复、彻底删除
  或整体清空。历史记录不跨进程保存。

## 快捷键

macOS 用 `⌘`，其他平台用 `Ctrl`：

| 快捷键 | 操作 |
|---|---|
| ⌘/Ctrl + N | 新建任务 |
| ⌘/Ctrl + F | 聚焦搜索框 |
| ⌘/Ctrl + Z | 撤销上一个任务操作 |
| ⌘/Ctrl + Shift + Z（或 Ctrl+Y） | 重做 |
| ⌘/Ctrl + D | 切换深色/浅色主题（会重建主窗口，偏好写入 Preferences） |

搜索框匹配标题、备注和标签，可与当前状态/分类筛选叠加。

## 标签筛选与批量操作

- **标签筛选**：列表顶部会把所有未删除任务的标签列成可点击胶囊；点一个标签立即筛选，
  再点一次或点“全部标签”清除。标签筛选与当前导航、搜索词叠加，例如
  “待办事项 + #论文”。切换导航时标签筛选保留；筛选条只在列表视图显示。
- **批量模式**：点工具栏“☑ 批量”，卡片左侧出现方形选择框。点击选择/取消，或用
  “全选可见 / 取消全选”；批量栏显示“已选 N / 可见 M 项”。可以批量“完成、删除、优先级、
  截止时间、加标签”。切到四象限/统计/回收站会自动退出；筛选或搜索变化会清空选择。
- **一条撤销**：每个批量操作只有一条历史，例如“批量完成 3 项”；一次撤销恢复整批，
  重做也整批。删除是软删除，会先确认移入回收站；批量完成只完成未完成目标，不反勾
  已完成任务，并保留重复任务生成后继的规则。
- **截止时间**：批量截止时间输入使用一句话解析（如“明天下午3点”“12月31日 18:00”）；
  留空会确认清除。带重复规则的任务不能清除截止时间，遇到这类选中项时整批不改。
- **失败保护**：任一目标校验失败（例如超标签上限、给重复任务清截止时间）时整批不变、
  选择保留并显示错误；成功后才清空选择并显示 5 秒撤销提示条。

## 任务管家 Agent

侧栏「任务管家 Agent」打开**离线规则 Agent**。它不联网、不调用大模型、不需要 API key：

- **先计划再确认**：输入一句整理指令 → 「生成计划」只读分析 → 预览目标与任务标题 →
  点「执行计划」才修改数据；
- **可执行的例子**：
  - `把逾期任务推迟到明天`（也可说 `把逾期任务改到明天下午3点`）
  - `完成今天到期的任务` / `删除已完成的任务`
  - `给 #论文 的任务加标签 #重要`
  - `把 #论文 的任务设为高优先级`
  - `今天先做什么？`（只读：用今日聚焦评分给出最多 3 项建议）
- **对象**：`逾期`、`今天到期`、`待办/未完成`、`已完成`、`所有任务`、`#标签`、`@分类`
  （也识别 `学习类` 等）；未写对象时默认未完成任务；
- **结果**：执行复用 v2.2 的批量 API，只产生一条撤销记录；删除仍是移入回收站；
  缺少时间/优先级/标签或没有匹配任务时，计划不可执行并给出原因；
- **范围**：一次只做一种操作，固定规则即可解释；不是通用聊天 AI，也不会自动在后台执行。

## 高级重复与提醒 2.0

编辑任务对话框中：

- **重复间隔**：1–365；对每天/每周/每月/每年重复都有效（如每 3 天、每 2 周）。
- **每周选**：仅「每周」重复可用；可多选周一到周日。不勾选时沿用当前截止日的星期。
  多选时，以当前截止日所在周（周一为锚点）为第 0 周，只在 `diff % interval == 0`
  的周里取下一个命中星期，因此「每 2 周 周一、周三」不会每周都提醒。
- **重复截止**：`yyyy-MM-dd`，可空；该日期当天仍允许生成，下一次晚于它就停止。
  它不能早于当前截止日期。
- **提前提醒**：截止前多少分钟提醒，0–10080；设置提前提醒必须有截止日期。
- **显示**：任务卡片详情/悬浮提示显示完整规则（如「每 2 周 周一、周三（至 2027-01-31）」）
  与「截止前 N 分钟提醒」；任务列表的截止小标签仍保留简短频率名。

## 数据安全

数据格式为 `{"version":3,"tasks":[...]}`。v3 在 v2 字段上增加
`recurrenceInterval`、`recurrenceWeekdays`、`recurrenceUntil`、`remindBeforeMinutes`。

- **v1 → v3**：首次读到没有 `version` 的旧文件时，先把原始字节原样保存为
  `backups/pre-migration-v1-<时间>.json`，再原子写入 v3；旧 `dueDate` 变成当天 23:59，
  旧已完成任务的 `completedAt` 留空，不伪造历史时间。
- **v2 → v3**：读到 `version:2` 时先原样备份为
  `backups/pre-migration-v2-<时间>.json`，再原子写入 v3；缺失的新字段取默认值
  （间隔 1、星期为空、无重复截止、提前 0 分钟）。
- **每日备份**：每次保存前，如果当天还没有备份且旧文件存在，就先把旧文件原样保存为
  `backups/daily-tasks-YYYY-MM-DD.json`；当天后续保存不会覆盖当天第一份备份。
- **原子写入**：先写同目录临时文件、`fsync`，再 `ATOMIC_MOVE + REPLACE_EXISTING`
  替换目标；平台不支持原子移动时退化为替换。失败会清理临时文件，原文件保持原样。
- **损坏不静默**：任何一条 v3 记录不合法、JSON 损坏或版本高于 3 都会抛
  `TaskStorageException`（带任务序号），不会跳过这条记录再覆盖原文件。
  若备份目录存在通过校验的最近备份，`Main` 会先询问是否从它恢复；拒绝或恢复失败后才显示
  警告并降级为内存模式：仍可操作，但修改不落盘、重启会丢失。
- **备份位置**：默认数据文件旁的 `backups/`，也可用 `JsonTaskRepository(Path, Path)` 显式指定。

## 数据与备份中心

主窗口左下角的「▤ 备份」按钮打开数据与备份中心；也可以随时在应用内修复数据：

- **备份列表**：按修改时间列出 `backups/*.json`，标注每日备份、迁移前备份、手动备份、
  恢复前/导入前快照、其他文件，以及任务数、大小和是否有效；无效备份保留并显示错误。
- **立即备份**：先等待保存队列落盘，再把当前数据原字节写为
  `manual-tasks-<yyyyMMdd-HHmmss-SSS>.json`。
- **恢复所选**：只允许有效备份。恢复前把当前主文件原样写成 `pre-restore-…json`，然后用
  备份里的任务原子替换主文件，并立刻重载内存状态、清空撤销/重做历史。
- **导出数据…**：把当前数据原子复制到任意路径；不能覆盖当前数据文件本身。
- **导入数据…**：只读校验外部 v1/v2/v3 JSON（不修改原文件），先写 `pre-import-…json`，再全量
  替换当前任务。导入是**全量替换**，不与现有任务合并。
- **启动恢复**：数据文件无法读取时，若发现最近的有效备份，会弹出确认框；用户确认后恢复并
  立即打开应用，不自动替用户作决定。恢复前快照保证还能退回损坏/恢复前的状态。
- **失败保护**：恢复/导入写入成功后若内存重载仍失败，任务内核会禁止继续修改和自动保存
  并显示专门错误；重启应用或重新恢复一次即可解除，避免旧内存状态覆盖刚写入的文件。
- 备份不会自动删除、加密或压缩；可以在备份目录中自行整理。列表每次都会逐份只读校验。
- 新快照统一命名为 `manual-tasks-`、`pre-restore-` 或 `pre-import-` 加
  `yyyyMMdd-HHmmss-SSS`；同一毫秒发生冲突会追加 `-1`、`-2`… 后缀。

## 代码结构

```
src/todolist/
├── Main.java                  程序入口、主题偏好加载、存储失败降级
├── model/                     不可变 Task v3、Subtask、Recurrence、RecurrenceRule、TaskDetails、TaskValidator、Priority
├── filter/                    TaskFilter 抽象类 + 状态/分类/关键词/今日/标签 + AndFilter
├── command/                   Add/Edit/Toggle/Delete/Restore/Purge/Subtask/Batch 等命令
├── service/                   TaskService（命令/事件/撤销历史）、TaskChange(Set)、FocusPlanner、
│                              CompletionTrend、QuadrantClassifier、TaskStats
├── storage/                   TaskRepository 接口、JsonTaskRepository v3、BackupService/BackupEntry、
│                              InMemory、JsonUtil
├── smart/                     NaturalLanguageParser、ParsedInput、FocusTimer
├── agent/                     TaskAgent（离线规则计划器/执行入口）
├── reminder/                  ReminderMonitor、ReminderStateStore、ReminderNotifier/SnoozeHandler
└── ui/                        Swing 外壳：MainFrame、TaskCardPanel、TaskEditorDialog、
                               QuadrantPanel、TrashPanel、StatsPanel、FocusDialog、
                               DataCenterDialog、AgentDialog、Theme 等

test/java/                     JUnit 5 测试（Maven 的 testSourceDirectory）
devtools/src/todolist/tools/   开发辅助：ClickCheck、ScreenshotTool、DemoRecorder（不进入正式 jar）
docs/                          设计说明、实施计划、截屏、UML
```

`TaskService` 不含任何 Swing 依赖：每次命令成功会产生 `TaskChangeSet`（每条变化带
before/after，origin 为 USER/UNDO/REDO/RELOAD）。界面收到事件后重新查询并复用未变化的卡片；
顺序变化由视图自己处理。撤销恢复命令前的整份快照，重做恢复命令后的快照，历史最多 100 条。
批量命令 (`BatchCommand`/`BatchEditCommand`) 仍在一次 `execute` 中提交，因此只有一条历史。

## 测试与开发工具

```bash
mvn test                 # JUnit 5：模型/存储/命令/规则/解析器/计时器/主题/编辑器解析
mvn package              # 产出 target/easytodo-2.4.0.jar，Main-Class: todolist.Main
```

开发工具已移出正式源码目录，不参与 Maven 编译，也不进入 jar。需要时：

```bash
javac -encoding UTF-8 -cp target/classes -d target/devtools \
  $(find devtools/src -name "*.java")
java -cp target/classes:target/devtools todolist.tools.ClickCheck
java -cp target/classes:target/devtools todolist.tools.ScreenshotTool /tmp/easytodo-shots
```

Windows 下 classpath 分隔符改为 `;`。`ClickCheck` 是原先的鼠标点击回归脚本，
`ScreenshotTool` 生成全部视图截图，`DemoRecorder` 是时间轴演示录制工具。

## Java 8 与兼容性

- 源码和字节码目标均为 Java 8，不使用 `var`、`List.of` 等新 API；
- 运行时仅依赖 JDK；JUnit 5 只存在于 test scope；
- 旧 v1 数据文件可直接打开，由启动流程自动迁移并保留备份；
- 旧版本的数据字段与主界面路径（新增/编辑/完成/删除/筛选/搜索/统计）保持可用。

## 文档

- [设计说明](docs/superpowers/specs/2026-12-25-easytodo-evolution-design.md)
- [实施计划](docs/superpowers/plans/2026-12-25-easytodo-evolution.md)
- [v2.1 数据恢复设计](docs/superpowers/specs/2026-12-25-easytodo-v2.1-recovery-design.md)
- [v2.1 实施计划](docs/superpowers/plans/2026-12-25-easytodo-v2.1-recovery.md)
- [v2.2 批量与标签设计](docs/superpowers/specs/2026-12-25-easytodo-v2.2-batch-tag-design.md)
- [v2.2 实施计划](docs/superpowers/plans/2026-12-25-easytodo-v2.2-batch-tag.md)
- [v2.3 离线任务管家设计](docs/superpowers/specs/2026-12-25-easytodo-v2.3-agent-design.md)
- [v2.3 实施计划](docs/superpowers/plans/2026-12-25-easytodo-v2.3-agent.md)
- [v2.4 高级重复与提醒设计](docs/superpowers/specs/2026-12-25-easytodo-v2.4-recurrence-reminders-design.md)
- [v2.4 实施计划](docs/superpowers/plans/2026-12-25-easytodo-v2.4-recurrence-reminders.md)
- [数据与备份中心截图](docs/screenshots/10_数据与备份.png)
- [标签筛选截图](docs/screenshots/11_标签筛选.png) · [批量操作截图](docs/screenshots/12_批量操作.png)
- [任务管家 Agent 截图](docs/screenshots/13_任务管家.png)
- [高级重复与提醒截图](docs/screenshots/14_高级重复与提醒.png)
- `docs/screenshots/`：各视图运行截图
- `docs/uml/uml_class_diagram.png`：v1 UML 类图（结构已扩展，类图仅作历史参考）

## 已知边界

- 撤销/重做历史只在本次运行中有效，不跨重启；
- 提醒仅在应用前台运行且 Swing 定时器检查到点时弹出非模态弹窗，没有系统级推送；
  去重与稍后提醒状态跨重启保存，但提醒状态文件缺失/损坏时按空状态开始（仍可提醒）；
- 重复截止日期只精确到日；每周多选按“当前截止日所在周为第 0 周”的锚定周计算；
- 规则解析不联网、不调用大模型；不理解的文字会留在标题里；
- 不提供云同步、账号、数据库或多端访问；
- 计时结束只提醒，不会自动替你勾选任何任务。
- 恢复与导入是全量替换，不合并任务；恢复/导入后旧撤销历史不可用，但磁盘上的
  `pre-restore`/`pre-import` 快照可以再次恢复。
- 备份列表逐份解析，备份很大或很多时打开“数据与备份”可能需要短暂等待；
  应用不自动清理旧备份。
- 标签筛选一次只选一个标签，不支持“同时含 A 且 B”的多标签交集；
- 批量选择只在当前列表的当前可见任务内有效，不跨筛选、搜索或重启保留；
  暂不提供命名的可保存筛选视图。
- 批量改截止时间使用一句话解析（没有图形日历选择器），也不支持批量改标题、备注、
  子任务、分类或重复规则。
- 离线任务管家 Agent 只覆盖 README 列出的有限中文句型，不是通用自然语言理解；
  一次只能执行一种操作、一个选择器，不支持联网大模型/语音，也不在后台自动运行。
