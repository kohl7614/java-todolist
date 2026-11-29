# To-Do List 任务清单管理系统

> Java 语言程序设计期末课程设计 · 简易 To-Do List 任务清单管理系统（选题 11：自定义项目）
> 纯 JDK 标准库实现（Java 8+），零第三方依赖，支持 Windows / macOS / Linux。

## 功能一览（共 10 项）

| # | 功能 | 说明 |
|---|------|------|
| 1 | 新增任务 | 标题、备注、优先级（高/中/低）、分类（工作/学习/生活/其他）、截止日期 |
| 2 | 编辑任务 | 双击卡片或点「编辑」按钮，弹窗修改全部属性 |
| 3 | 删除任务 | 单条删除 + 一键清除全部已完成任务 |
| 4 | 完成/撤销 | 圆形勾选框切换状态，已完成任务加删除线并自动下沉 |
| 5 | 状态筛选 | 全部任务 / 待办事项 / 已完成 三种视图 |
| 6 | 分类筛选 | 按工作 / 学习 / 生活 / 其他快速查看 |
| 7 | 关键词搜索 | 按标题与备注实时过滤，可与状态、分类筛选叠加组合 |
| 8 | 智能排序 | 未完成按「截止日期 → 优先级 → 创建时间」排序，已完成自动下沉 |
| 9 | 统计分析 | 指标卡 + 完成率圆环图 + 分类分布 + 优先级分布条形图，逾期红色高亮 |
| 10 | 数据持久化 | JSON 文件自动保存（`~/.easytodo/tasks.json`），重启数据不丢失 |

## 编译与运行

### 方式一：脚本一键运行
- macOS / Linux：双击 `编译运行.command`（或在终端执行 `./编译运行.command`）
- Windows：双击 `编译运行.bat`

### 方式二：命令行
```bash
# 编译（必须 -encoding UTF-8）
javac -encoding UTF-8 -d bin $(find src -name "*.java")     # macOS / Linux
# Windows PowerShell：
# Get-ChildItem -Recurse -Filter *.java src | ForEach-Object { $_.FullName } | Out-File sources.txt
# javac -encoding UTF-8 -d bin @sources.txt

# 运行
java -cp bin todolist.Main
```

要求：本机安装 JDK 8 或更高版本（`java -version` 可验证）。

## 项目结构

```
src/todolist/
├── Main.java              程序入口（主题初始化、服务装配、存储降级）
├── model/                 领域模型：Task（不可变实体）、Priority（枚举）
├── exception/             自定义异常体系：TaskException ← Validation/Storage
├── storage/               数据访问层：TaskRepository 接口、JSON/内存两种实现、
│                          JsonUtil（自研递归下降 JSON 解析器，约 180 行）
├── filter/                抽象筛选器 TaskFilter + 四个子类 + AndFilter 组合器
├── service/               业务层：TaskService（增删改查/排序/统计/观察者）、
│                          TaskChangeListener（观察者接口）、TaskStats（统计值对象）
├── ui/                    界面层：主窗口、卡片列表、编辑对话框、统计面板、
│                          胶囊按钮/圆角输入框等自定义组件、Theme 主题
└── tools/                 ScreenshotTool（自动生成运行截图）、
                           ClickCheck（自动化点击回归测试）
```

## 交互与响应性设计

- 勾选框在**鼠标按下瞬间**先闪现「已勾选」效果（约 0.16 秒），随后真正切换状态，
  已完成任务立即从筛选视图中消失——点击反馈即时可见；
- 数据自动保存在**后台线程**异步执行，界面操作（勾选/删除/编辑）不被磁盘 IO 阻塞；
- 程序退出时自动等待未完成的保存落盘，最后几次修改不会丢失。

## 面向对象知识点覆盖

- **接口**：TaskRepository、TaskChangeListener、TaskCardPanel.Callback
- **抽象类**：TaskFilter、TaskException
- **继承**：仓库双实现、四种筛选器、异常子类
- **多态**：query(filter) 动态分派、repository 字段可替换
- **枚举**：Priority（携带名称/颜色/权重）
- **异常处理**：自定义受检异常体系、界面友好提示、存储失败自动降级
- **设计模式**：观察者模式（数据变更通知）、组合模式（AndFilter）
- **集合与 IO**：List/Map/只读视图、NIO Files + UTF-8

## 数据说明

- 数据文件位置：`用户主目录/.easytodo/tasks.json`（UTF-8），首次运行自动创建。
- 删除该文件即可重置数据。

## 文档

- `docs/screenshots/`：5 张运行界面截图
- `docs/uml/uml_class_diagram.png`：系统 UML 类图
