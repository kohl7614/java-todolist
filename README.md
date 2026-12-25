# To-Do List 任务清单管理系统（EasyToDo v2）

> Java 语言程序设计期末课程设计 · 纯 JDK 标准库（Java 8+）· Swing 桌面端 · 运行时零第三方依赖

EasyToDo 是一个每天可以放心使用的本地待办工具：任务数据只保存在自己的电脑里，
每次操作都会发出带前后内容的事件，支持撤销/重做、回收站、自动迁移与自动备份。
它在 v1 课程设计的基础上补全了可测试内核，并加入今日聚焦、四象限、趋势统计、
深色主题、标签/子任务/重复任务、一句话中文录入与专注计时。

## 功能概览

| 领域 | 能力 |
|---|---|
| 任务 | 新增、编辑、完成/撤销、软删除、回收站恢复/彻底删除/清空、子任务进度 |
| 组织 | 分类、标签（可搜索）、截止时刻、优先级、预计耗时、重复规则 |
| 视图 | 全部、待办、已完成、分类、今日聚焦（可解释评分）、四象限、回收站 |
| 统计 | 总数/完成/待办/逾期指标、完成率圆环、分类与优先级分布、最近 7 天完成趋势 |
| 可靠 | v2 JSON、v1 自动迁移、迁移前备份、每日备份、临时文件 + fsync + 原子替换 |
| 智能 | 一句话规则解析（日期/时刻/优先级/标签/分类/耗时/重复）、今日优先评分、专注计时 |
| 体验 | 深色主题、快捷键、撤销删除提示条、系统托盘到期提醒 |

## 快速开始

要求：JDK 8 或更高版本、Maven 3.9+。运行时不需要 Maven，也无需任何第三方 jar。

```bash
# 编译 + 跑全部 JUnit 5 测试 + 打包
mvn verify

# 可执行 jar
java -jar target/easytodo-2.0.0.jar
```

也可以双击 `编译运行.command`（macOS/Linux）或 `编译运行.bat`（Windows）；
脚本会自动调用 `mvn -q package`。开发时单独跑测试：`mvn test`。

数据默认写入 `用户主目录/.easytodo/tasks.json`；备份在同目录 `backups/`。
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
- 其余文字保留为标题，统一交给 TaskValidator 做长度等校验。

## 今日、四象限与提醒

- **今日聚焦**：未完成、未删除、截止日期不晚于今天的任务。评分：高/中/低优先级
  30/18/8 分；已逾期 +50，今天稍后到期 +35（互斥）；预计 1–15 分钟 +5、16–30 分钟 +2；
  同分按截止时刻、优先级、创建时间、id 排序。鼠标悬停卡片可看具体任务详情。
- **四象限**：重要 = 高优先级；紧急 = 未完成且截止日期不晚于今天。
  已完成和已删除任务不会出现。
- **到期提醒**：未完成、未删除且 `dueAt <= now` 的任务会提醒；同一任务的同一截止时刻
  在本次运行内只提醒一次。优先显示系统托盘消息，不支持托盘时退回弹窗；UI 每 30 秒检查一次。
- **重复任务**：完成后最多生成一个后继任务，先推进一个周期并在必要时继续推进到未来；
  子任务状态重置；同一父任务已有后继时不会重复生成；撤销完成会连同后继一起撤销。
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

## 数据安全

数据格式为 `{"version":2,"tasks":[...]}`。

- **v1 → v2**：首次读到没有 `version` 的旧文件时，先把原始字节原样保存为
  `backups/pre-migration-v1-<时间>.json`，再原子写入 v2；旧 `dueDate` 变成当天 23:59，
  旧已完成任务的 `completedAt` 留空，不伪造历史时间。
- **每日备份**：每次保存前，如果当天还没有备份且旧文件存在，就先把旧文件原样保存为
  `backups/daily-tasks-YYYY-MM-DD.json`；当天后续保存不会覆盖当天第一份备份。
- **原子写入**：先写同目录临时文件、`fsync`，再 `ATOMIC_MOVE + REPLACE_EXISTING`
  替换目标；平台不支持原子移动时退化为替换。失败会清理临时文件，原文件保持原样。
- **损坏不静默**：任何一条 v2 记录不合法、JSON 损坏或版本高于 2 都会抛
  `TaskStorageException`（带任务序号），不会跳过这条记录再覆盖原文件。
  `Main` 会显示明确警告并降级为内存模式：仍可操作，但修改不落盘、重启会丢失。
- **备份位置**：默认数据文件旁的 `backups/`，也可用 `JsonTaskRepository(Path, Path)` 显式指定。

## 代码结构

```
src/todolist/
├── Main.java                  程序入口、主题偏好加载、存储失败降级
├── model/                     不可变 Task v2、Subtask、Recurrence、TaskDetails、TaskValidator、Priority
├── filter/                    TaskFilter 抽象类 + 状态/分类/关键词/今日 + AndFilter
├── command/                   Add/Edit/Toggle/Delete/Restore/Purge/Subtask 等命令
├── service/                   TaskService（命令/事件/撤销历史）、TaskChange(Set)、FocusPlanner、
│                              CompletionTrend、QuadrantClassifier、TaskStats
├── storage/                   TaskRepository 接口、JsonTaskRepository v2、InMemory、JsonUtil
├── smart/                     NaturalLanguageParser、ParsedInput、FocusTimer
├── reminder/                  ReminderMonitor 与 ReminderNotifier 接口
└── ui/                        Swing 外壳：MainFrame、TaskCardPanel、TaskEditorDialog、
                               QuadrantPanel、TrashPanel、StatsPanel、FocusDialog、Theme 等

test/java/                     JUnit 5 测试（Maven 的 testSourceDirectory）
devtools/src/todolist/tools/   开发辅助：ClickCheck、ScreenshotTool、DemoRecorder（不进入正式 jar）
docs/                          设计说明、实施计划、截屏、UML
```

`TaskService` 不含任何 Swing 依赖：每次命令成功会产生 `TaskChangeSet`（每条变化带
before/after，origin 为 USER/UNDO/REDO）。界面收到事件后重新查询并复用未变化的卡片；
顺序变化由视图自己处理。撤销恢复命令前的整份快照，重做恢复命令后的快照，历史最多 100 条。

## 测试与开发工具

```bash
mvn test                 # JUnit 5：模型/存储/命令/规则/解析器/计时器/主题/编辑器解析
mvn package              # 产出 target/easytodo-2.0.0.jar，Main-Class: todolist.Main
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
- `docs/screenshots/`：各视图运行截图
- `docs/uml/uml_class_diagram.png`：v1 UML 类图（结构已扩展，类图仅作历史参考）

## 已知边界

- 撤销/重做历史只在本次运行中有效，不跨重启；
- 提醒去重只在本次运行中有效，重启后仍逾期的任务会再提醒一次；
- 规则解析不联网、不调用大模型；不理解的文字会留在标题里；
- 不提供云同步、账号、数据库或多端访问；
- 计时结束只提醒，不会自动替你勾选任何任务。
