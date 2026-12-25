# EasyToDo 路线 A 完整演进 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Use the superpowers:test-driven-development skill for every behavior change. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** 在保留 Java 8 / Swing / 零运行时依赖的前提下，完成路线 A 的全部四层：工程化地基、可测试内核、完整任务功能、规则型智能能力。

**Architecture:** `TaskService` 以不可变 `Task` 快照、`TaskCommand` 与带 before/after 的 `TaskChangeSet` 驱动界面；`JsonTaskRepository` 负责 v2 迁移、每日备份和原子替换；今日评分、四象限、趋势、提醒、中文解析、专注计时都在无 Swing 的纯 Java 类中。Swing 只是事件订阅者和命令发起者。

**Tech Stack:** Java 8, Maven 3.9, JUnit 5 (test only), Swing, JDK JSON utility (no runtime dependencies), GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-25-easytodo-evolution-design.md`

## Global Constraints

- Source/target Java 8. Do not use Java 9+ APIs.
- No third-party runtime dependencies. JUnit only in test scope.
- Do not import Swing/AWT UI types from kernel packages.
- User has forbidden commit/push/tag this round. Finish every task with a ledger line and test result; do NOT run git commit, push, or tag.
- Preserve the existing three modified files and untracked `DemoRecorder.java`; tests must continue to compile all main sources after every task.
- Do not alter top-level zip/report/video files. Checksums are recorded in `.superpowers/sdd/2026-12-25-easytodo-evolution/top-level-artifact-sha256.txt`.
- Every behavior change gets a failing test first. Read every command result and record deviations as Rulings in the ledger.

## Review Focus

1. A malformed v2 record must never be skipped then overwritten; it must fail loudly and leave the file byte-identical.
2. A v1 completed task must migrate without inventing a completion time; the pre-migration backup must equal the original bytes.
3. Toggling a recurring task off and on must not duplicate its successor; undoing completion must remove the successor too.
4. Natural-language times like `下午3点` and `3点30分` must not be mistaken for durations/dates; a time already passed today uses tomorrow.
5. Score ties must have deterministic ordering and today's set must be midnight-local-date based, not UTC.

---

### Task 1: Maven / CI / devtools foundation

**Files:**
- Create: `pom.xml`, `.github/workflows/ci.yml`
- Create: `test/java/todolist/service/BaselineServiceTest.java`, `test/java/todolist/storage/JsonUtilTest.java`
- Move: `src/todolist/tools/*` → `devtools/src/todolist/tools/*`
- Modify: `.gitignore`, `编译运行.command`, `编译运行.bat`

**Interfaces:**
- Produces: `mvn test`, `mvn package`; artifact `target/easytodo-2.0.0.jar` with `Main-Class: todolist.Main`.
- Consumes: existing `TaskService`, `JsonUtil`.

- [x] Write baseline JUnit tests for empty-title validation, add/toggle persistence via InMemoryTaskRepository, and JSON round-trip.
- [x] Add pom (compiler 3.8.1, surefire 3.2.5, jar 3.3.0, junit-jupiter 5.10.2) and CI on Temurin 8; move devtools out of the Maven source tree; update scripts to use Maven.
- [x] Run `mvn -q test` and confirm baseline tests pass; `mvn -q -DskipTests package` creates the jar.
- [x] Ledger line: tests and artifact path.

### Task 2: Task v2 model and validation

**Files:**
- Create: `src/todolist/model/Subtask.java`, `Recurrence.java`, `TaskDetails.java`, `TaskValidator.java`
- Modify: `src/todolist/model/Task.java`
- Create tests: `test/java/todolist/model/RecurrenceTest.java`, `TaskModelTest.java`, `TaskValidatorTest.java`

**Interfaces:**
- `Subtask(String title, boolean completed)`, `withCompleted(boolean)`, getters.
- `Recurrence.NONE/DAILY/WEEKLY/MONTHLY/YEARLY`, `next(LocalDateTime)` (month-end/leap safe), `label()`.
- `Task.toBuilder()` with all v2 fields; legacy 8-arg constructor remains.
- `Task.withCompleted(boolean, LocalDateTime)`, `withDeleted(boolean, LocalDateTime)`, `nextOccurrence(int, LocalDateTime)`, `isOverdue(LocalDateTime)`, `dueText(LocalDateTime)`, `getDueAt()`, `getCompletedAt()`, `getSubtasks()`, `getTags()`, `getRecurrence()`, `getEstimatedMinutes()`, `isDeleted()`, `getDeletedAt()`, `getRecurrenceParentId()`, `getDueDate()` derived.
- `TaskDetails` value object + `TaskDetails.fromTask(Task)`; `TaskValidator.validate(TaskDetails)` normalizes and throws `TaskValidationException`.
- Produces normalized details for commands; `Task.equals/hashCode` cover all fields.

- [x] RED: recurrence month-end `2026-01-31T09:00 + MONTHLY -> 2026-02-28T09:00`; leap year; `NONE.next(null)`.
- [x] RED: builder immutability, completion/deletion timestamps, `nextOccurrence` resetting subtasks and advancing past now.
- [x] RED: validator rejects empty title, >50 chars, blank/too-long subtasks, >15 tags, invalid estimate, recurrence without dueAt; trims and dedups tags.
- [x] Implement models/validator; keep all current UI compiling via legacy constructor and getters.
- [x] Run full `mvn test`; ledger line.

### Task 3: JSON v2 with migration, backup, atomic replacement

**Files:**
- Modify: `src/todolist/storage/JsonTaskRepository.java`
- Create: `test/java/todolist/storage/JsonTaskRepositoryTest.java` (may extend JsonUtilTest)

**Interfaces:**
- Constructors: `JsonTaskRepository()`, `(Path file)`, `(Path file, Path backupDir)`.
- `load()`: v1/no version -> migrate to v2; v2 -> read all including deleted; no file -> empty; corrupt row/unsupported version -> `TaskStorageException` with row index and no mutation.
- `save(List<Task>)`: backup current file once per local day then atomic replace with v2.
- Backups: `<backupDir>/pre-migration-v1-*.json` raw bytes; `<backupDir>/daily-tasks-YYYY-MM-DD.json` once per day.
- JSON v2 fields exactly: `version`, `tasks[]` with all Task getters listed in the spec (`dueAt`, `completedAt`, `subtasks`, `tags`, `recurrence`, `estimatedMinutes`, `deleted`, `deletedAt`, `recurrenceParentId`).

- [x] RED: v1 JSON (including one completed legacy task) loads with dueAt 23:59, completedAt null, v2 file and migration backup; backup bytes equal original bytes.
- [x] RED: round-trip of every new field; malformed record throws and target file is byte-identical; no `.tmp-*` left.
- [x] RED: saving twice in one day creates exactly one daily backup containing the previous file; no temp residue.
- [x] Implement migration/serialization/backup/atomic writer. Do not silently skip invalid rows.
- [x] Run full `mvn test`; ledger line.

### Task 4: Events, commands, undo/redo core

**Files:**
- Create: `src/todolist/service/TaskChange.java`, `TaskChangeSet.java`, `TaskCommand.java`, and command classes in `src/todolist/command/` for add/edit/toggle/delete/restore/purge/empty-trash/clear-completed/add-subtask/toggle-subtask/remove-subtask
- Modify: `src/todolist/service/TaskService.java`, `TaskChangeListener.java`
- Modify UI listener signatures only (no behavior change yet): `MainFrame`, `TaskListPanel`, `StatsPanel` implement `onTasksChanged(TaskChangeSet)`.
- Create tests: `test/java/todolist/service/TaskServiceCommandTest.java`

**Interfaces:**
- `TaskCommand { String description(); List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException; }`
- `TaskChange` getters: `getBefore()`, `getAfter()`, `getKind()` (ADDED/UPDATED/REMOVED), `getTaskId()`, `isSoftDeleted()` / `isRestored()`.
- `TaskChangeSet`: `getRevision()`, `getOrigin()` (`USER/UNDO/REDO`), `getChanges()`, `isEmpty()`.
- `TaskChangeListener.onTasksChanged(TaskChangeSet changes)`.
- `TaskService(TaskRepository)` and `TaskService(TaskRepository, Clock)`; `addTask(TaskDetails)`, `editTask(int, TaskDetails)`, legacy `addTask(8 args)`/`updateTask(Task)`, `toggleComplete`, `removeTask` (soft), `restoreTask`, `purgeTask`, `emptyTrash`, `clearCompleted` (soft).
- History: `canUndo/canRedo/undo/redo/undoDescription/redoDescription`; limit 100; new edit clears redo; undo/redo emit reversed/forward diff events and persist.
- Reads: `getAllTasks()` active only, `getDeletedTasks()`, `query(TaskFilter)`, `getClock()`, `getTaskById(int)`.
- Service generates `TaskChangeSet.diff(...)`, notifies synchronously, then queues snapshot save.
- `TaskChangeSet` does not carry sort order; views re-query order and may reuse unchanged cards.

- [x] RED: add emits one ADDED event with before null and full after; edit emits before/after; listener sees data state and event; undo restores exact prior snapshot + origin UNDO; redo origin REDO; redo stack cleared by new command; history capped at 100.
- [x] RED: recurring completion adds exactly one successor, toggling off/on does not duplicate, undo removes successor together; next due advances past now.
- [x] RED: soft delete remains persisted in getAll? (must be missing) but appears in trash; restore/purge/emptyTrash/clearCompleted behavior.
- [x] RED: subtask add/toggle/remove commands edit immutable task lists and validate indexes.
- [x] Implement commands/history. Keep legacy task methods working for existing UI. Run full `mvn test`; ledger line.

### Task 5: Rules — today, quadrants, trend, reminders

**Files:**
- Create: `src/todolist/filter/TodayFilter.java`, `src/todolist/service/FocusScore.java`, `FocusPlanner.java`, `CompletionTrend.java`, `Quadrant.java`, `QuadrantClassifier.java`, `src/todolist/reminder/Reminder.java`, `ReminderMonitor.java`, `ReminderNotifier.java`
- Modify: `TaskStats.java`, `KeywordFilter.java`, `TaskService.java` (statistics/trend/reminder read methods as needed)
- Create tests: `test/java/todolist/service/RulesTest.java`, `test/java/todolist/reminder/ReminderMonitorTest.java`

**Interfaces:**
- `TodayFilter(Clock)` + `TodayFilter(LocalDate)`; accepts active, incomplete tasks with `dueAt.toLocalDate() <= today`.
- `FocusScore { getTask(), getScore(), getReason() }`; `FocusPlanner.score(Task, LocalDateTime)`, `rank(List<Task>, LocalDateTime)`, `comparator(LocalDateTime)`; definition exactly as spec.
- `Quadrant` enum with Chinese labels; `QuadrantClassifier.of(Task, LocalDateTime)` returns null for completed/deleted; importance = HIGH, urgency = dueAt local date <= today.
- `CompletionTrend.lastDays(List<Task>, int, LocalDate)` and `DayCount`; excludes deleted; uses completedAt local date.
- `Reminder(taskId,title,dueAt)`, `ReminderMonitor.check(List<Task>, LocalDateTime)`; dedupe by id+dueAt; due only once. `ReminderNotifier.notify(Reminder)` interface.
- `KeywordFilter` also searches tags case-insensitively.

- [x] RED: today filter date boundary; score values, overdue/today bonus, sort tie-breakers; noon/midnight local date.
- [x] RED: quadrant classification all four cells + completed/deleted excluded.
- [x] RED: 7-day trend counts active tasks with completedAt on local dates, ignores null completedAt/deleted/outside window.
- [x] RED: reminder due once, not before, re-arms if dueAt changes, skips completed/deleted.
- [x] Implement rules and read methods; run full `mvn test`; ledger line.

### Task 6: Rule-based Chinese quick-add parser

**Files:**
- Create: `src/todolist/smart/ParsedInput.java`, `NaturalLanguageParser.java`
- Create tests: `test/java/todolist/smart/NaturalLanguageParserTest.java`

**Interfaces:**
- `NaturalLanguageParser(Clock)`; `parse(String input)` and `parse(String input, LocalDateTime now)` returning `ParsedInput`. `@分类` only recognizes the four existing categories.
- `ParsedInput`: title, dueAt, priority, tags, category, recurrence, estimatedMinutes, `toTaskDetails()`; defaults MEDIUM/“其他”/NONE/0/empty.
- Rules exactly as spec; examples: `明天下午3点 复习高数 #学习 高优先级`; time-only rolls to tomorrow if already passed; duration uses `!45分钟` or `预计/耗时45分钟`; recurrence-only defaults today 23:59.
- Produces `TaskDetails` so `TaskService.addTask()` validation remains the single guard.

- [x] RED: representative examples and defaults; date/time parsing; title token removal.
- [x] RED: timezone-fixed tests at 09:00 and 17:00 for time-only input; `下午3点` -> 15:00; `3点30分` -> 03:30 not duration.
- [x] RED: tags dedup, priority, category, duration, recurrence-only, empty title stays empty.
- [x] Implement parser; run full `mvn test`; ledger line.

### Task 7: Focus timer state machine

**Files:**
- Create: `src/todolist/smart/FocusTimer.java`
- Create tests: `test/java/todolist/smart/FocusTimerTest.java`

**Interfaces:**
- `FocusTimer` mutable state machine: `start(int totalSeconds, long nowEpochSec)`, `pause(now)`, `resume(now)`, `reset()`, `tick(now)` (true exactly once when newly finished), `remainingSeconds(now)`, `getState()`, `getTotalSeconds()`.
- States: `IDLE, RUNNING, PAUSED, FINISHED`; total 1..86400.

- [x] RED: start/remaining/pause/resume/finish-once/reset, invalid duration.
- [x] Implement minimal timer; run full `mvn test`; ledger line.

### Task 8: Task card / editor / list event wiring

**Files:**
- Modify: `TaskCardPanel.java`, `TaskListPanel.java`, `TaskEditorDialog.java`
- Create tests: `test/java/todolist/ui/TaskEditorParsingTest.java` only for package-private pure helpers (subtask lines, time-of-day parsing)

**Interfaces:**
- TaskCardPanel displays subtask progress/tags/repeat and uses `dueText(now)`; callback unchanged; `getTask()` added.
- TaskListPanel accepts `TaskChangeSet`, reuses unchanged cards by id (only creates/replaces changed cards), `setSortComparator(Comparator<Task>)`, keeps `applyFilter`.
- TaskEditorDialog edits title/note/priority/category/dueAt/tags/recurrence/estimate/subtasks; labels `[x]` done lines; adds/edits via service and catches `TaskException`.
- Pure helper methods for parsing time and subtask text; legacy automation getters stay.

- [x] RED: helper tests for valid/invalid times and subtask `[x]` parsing, trimming, blank lines.
- [x] Implement UI changes; compile and run `mvn test`.

### Task 9: Main window integration — views, undo toast, shortcuts, trend, theme

**Files:**
- Modify: `MainFrame.java`, `StatsPanel.java`, `Theme.java`, `PillButton.java`, `RoundTextField.java`, and colors in `TaskCardPanel`/`TaskEditorDialog` as needed for dark palette.
- Create: `TrashPanel.java`, `QuadrantPanel.java`
- Create test: `test/java/todolist/ui/ThemeTest.java` for light/dark palette switch (no window needed)

**Interfaces:**
- MainFrame: new nav items Today / Quadrants / Trash; Today uses `TodayFilter` + FocusPlanner ordering; Stats wrapped in scroll with `CompletionTrend`.
- quick-add bar: `NaturalLanguageParser` -> `service.addTask(parsed.toTaskDetails())`; enter or button.
- Undo/redo buttons (disabled according to history) + menu shortcut mask bindings: N new, F search, Z undo, Shift+Z redo, D theme.
- Deleting one active task shows a 5-second bottom undo bar whose 撤销 calls service.undo(); list events update status.
- Theme: mutable palette, `isDark()`, `setDark(boolean)`, `toggle()`, persistence via Preferences only on user toggle; rebuild main frame; old frame detach listeners/timers.
- TrashPanel restore/purge/empty; QuadrantPanel 2x2 TaskCardPanel columns with callbacks.
- StatsPanel draws 7-day trend from `service.completionTrend(7)`.

- [x] RED: palette switches all core colors and back; tests run headless.
- [x] Implement panels, wiring, dark palette; keep `ForScreenshot` methods and old automation compatibility compiling.
- [x] Run full `mvn test`.

### Task 10: Smart/focus/reminder UI + documentation + whole verification

**Files:**
- Create: `FocusDialog.java`, `SwingReminderNotifier.java`
- Modify: `MainFrame.java` (focus button, reminder timer), `README.md`, `编译运行.*` docs, possibly `.gitignore`.
- Create final verification notes in `.superpowers/sdd/2026-12-25-easytodo-evolution/final-verification.md` (not a deliverable spec).

- [x] Wire FocusDialog to FocusTimer + Swing Timer; focus button in sidebar/toolbar.
- [x] Wire ReminderMonitor + SwingReminderNotifier (system tray fallback dialog) with 30s timer; avoid duplicate tray icons.
- [x] Update README: new features, Maven commands, data/backups/recovery/trash, shortcuts, quick input grammar, limitations, Java 8.
- [x] Run `mvn clean verify`; compile devtools separately against `target/classes`; run packaged jar smoke start; verify all JUnit tests under `test/java`.
- [x] Verify top-level artifact SHA-256 unchanged and `git diff --check`; summarize working tree stat.
- [x] Dispatch one fresh-context code reviewer on whole working tree + spec + plan; fix Critical/Important with RED->GREEN tests; rerun `mvn clean verify`.
- [x] Final ledger: all rulings/deferred minors, no commit made.

## Execution notes

- Use `.superpowers/sdd/2026-12-25-easytodo-evolution/progress.md` as the ledger.
- Because the user forbids Git writes, this plan deliberately has no commit steps. Record each completed task with the command used and result.
- If a test fails for a reason not intended by its RED step, use systematic debugging; do not weaken assertions.
