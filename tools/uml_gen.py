#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成课程设计报告用的 UML 类图（matplotlib 手绘版，无需额外依赖）。

布局经过精确规划：左列自上而下为 exception / filter / model 三个包，
右侧上部为 storage 包，中部为 service 条带，下部为 ui 包，
连线走预留的空隙通道，避免穿越类框。"""
import math
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import Rectangle, FancyArrowPatch, FancyBboxPatch
from matplotlib.font_manager import fontManager

candidates = ["PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", "Arial Unicode MS", "Songti SC"]
avail = set(f.name for f in fontManager.ttflist)
zh = next((c for c in candidates if c in avail), "Arial Unicode MS")
plt.rcParams["font.family"] = ["sans-serif"]
plt.rcParams["font.sans-serif"] = [zh, "DejaVu Sans"]
plt.rcParams["axes.unicode_minus"] = False
print("使用中文字体:", zh)

INK = "#2B2F3A"
TITLE_BG = "#EAF0FE"
SOFT_BG = "#F7F9FF"
PKG_EDGE = "#B9C2D8"

fig, ax = plt.subplots(figsize=(18, 18.6), dpi=170)
ax.set_xlim(0, 212)
ax.set_ylim(228, 0)   # y 轴向下
ax.axis("off")

boxes = {}

def pkg(name, x, y, w, h, color="#F3F5FA"):
    ax.add_patch(FancyBboxPatch((x, y), w, h, boxstyle="round,pad=1.0,rounding_size=2",
                                facecolor=color, edgecolor=PKG_EDGE, linewidth=1.0,
                                linestyle=(0, (5, 3)), zorder=1))
    ax.text(x + 3, y + 3.6, "package: " + name, fontsize=9.5, style="italic",
            color="#6A7390", zorder=2, fontweight="bold")

def nb(name, x, y, w, attrs, methods, stereo=None, kind="normal", tfs=9.6):
    """新建类框，自动计算高度并记录边界。kind: normal/abstract/interface/enum"""
    title_h = 8.0 if stereo else 6.4
    line_h = 3.4
    a_h = 1.2 + line_h * max(len(attrs), 0.62) + 1.2
    m_h = 1.2 + line_h * max(len(methods), 0.62) + 1.2
    h = title_h + a_h + m_h
    bg = {"abstract": "#FFF4E6", "interface": "#E9F7F1", "enum": "#E9F7F1"}.get(kind, SOFT_BG)
    ax.add_patch(Rectangle((x, y), w, h, facecolor=bg, edgecolor=INK, linewidth=1.1, zorder=3))
    ax.add_patch(Rectangle((x, y), w, title_h, facecolor=TITLE_BG if kind == "normal" else bg,
                           edgecolor=INK, linewidth=1.1, zorder=4))
    if stereo:
        ax.text(x + w / 2, y + title_h * 0.38, stereo, ha="center", va="center",
                fontsize=8.0, style="italic", color="#4E7CF6", zorder=5)
        ax.text(x + w / 2, y + title_h * 0.76, name, ha="center", va="center",
                fontsize=tfs, fontweight="bold", color=INK, zorder=5)
    else:
        ax.text(x + w / 2, y + title_h * 0.58, name, ha="center", va="center",
                fontsize=tfs, fontweight="bold", color=INK, zorder=5)
    ty = y + title_h + 2.6
    for s in attrs:
        ax.text(x + 2.0, ty, s, ha="left", va="center", fontsize=8.0, color=INK, zorder=5)
        ty += line_h
    ty += 1.4
    ax.plot([x, x + w], [ty - 1.7, ty - 1.7], color=INK, lw=0.9, zorder=5)
    for s in methods:
        ax.text(x + 2.0, ty + 0.9, s, ha="left", va="center", fontsize=8.0, color=INK, zorder=5)
        ty += line_h
    boxes[name] = (x, y, w, h)
    return y + h

def edge(name, fx, fy, dx=0, dy=0):
    x, y, w, h = boxes[name]
    return (x + w * fx + dx, y + h * fy + dy)

def _style(kind):
    return {"inherit": ("-", 14), "realize": ((0, (4, 3)), 14),
            "dep": ((0, (4, 3)), 10), "assoc": ("-", 10)}[kind]

def _seg(p1, p2, kind, head=True):
    ls, ms = _style(kind)
    ax.add_patch(FancyArrowPatch(p1, p2, arrowstyle="-|>" if head else "-",
                                 mutation_scale=ms, color=INK, lw=1.15, linestyle=ls,
                                 zorder=2, shrinkA=1.5 if head else 0,
                                 shrinkB=1.5 if head else 0))

def _label(p1, p2, text, lpos=0.5, loff=(0, -1.6)):
    mx = p1[0] + (p2[0] - p1[0]) * lpos + loff[0]
    my = p1[1] + (p2[1] - p1[1]) * lpos + loff[1]
    ax.text(mx, my, text, fontsize=7.8, ha="center", va="center",
            color="#5A6280", zorder=6,
            bbox=dict(boxstyle="round,pad=0.15", fc="white", ec="none", alpha=0.9))

def arrow(a, b, kind="assoc", label=None, fa=(0.5, 1.0), ta=(0.5, 0.0),
          fd=(0, 0), td=(0, 0), lpos=0.5, loff=(0, -1.6), rad=0.0):
    p1, p2 = edge(a, *fa, *fd), edge(b, *ta, *td)
    ls, ms = _style(kind)
    ax.add_patch(FancyArrowPatch(p1, p2, arrowstyle="-|>", mutation_scale=ms,
                                 color=INK, lw=1.15, linestyle=ls,
                                 connectionstyle=f"arc3,rad={rad}", zorder=2,
                                 shrinkA=1.5, shrinkB=1.5))
    if label:
        _label(p1, p2, label, lpos, loff)

def poly_arrow(points, kind="dep", label=None, lseg=0, lpos=0.5, loff=(0, -1.6)):
    n = len(points)
    for i in range(n - 1):
        _seg(points[i], points[i + 1], kind, head=(i == n - 2))
    if label:
        _label(points[lseg], points[lseg + 1], label, lpos, loff)

def diamond_link(a, b, fa=(1.0, 0.5), ta=(0.0, 0.5)):
    p1, p2 = edge(a, *fa), edge(b, *ta)
    ax.plot([p1[0], p2[0]], [p1[1], p2[1]], color=INK, lw=1.15, zorder=2)
    ang = math.atan2(p2[1] - p1[1], p2[0] - p1[0])
    s = 2.0
    d = [(0, 0), (1.4 * s, 0.45 * s), (2.0 * s, 0), (1.4 * s, -0.45 * s)]
    ca, sa = math.cos(ang), math.sin(ang)
    xs = [p1[0] + dx * ca - dy * sa for dx, dy in d]
    ys = [p1[1] + dx * sa + dy * ca for dx, dy in d]
    ax.fill(xs, ys, facecolor="white", edgecolor=INK, lw=1.1, zorder=4)

# ==================== 包与类的布局 ====================
# ---------- 左上：exception ----------
pkg("exception", 4, 4, 56, 68, color="#FFF1F1")
nb("TaskException", 8, 10, 48, ["受检异常的公共父类"], ["+ getMessage()"],
   stereo="<<abstract>>", kind="abstract")
nb("TaskValidationException", 8, 32, 48, ["数据校验失败（如标题为空）"], [], tfs=8.6)
nb("TaskStorageException", 8, 52, 48, ["数据文件读写失败"], [], tfs=8.6)

# ---------- 左中：filter ----------
pkg("filter", 4, 76, 56, 72, color="#FDF6EC")
nb("TaskFilter", 8, 84, 48, ["抽象筛选规则"], ["+ accept(t : Task)", "+ and(other) : TaskFilter"],
   stereo="<<abstract>>", kind="abstract")
nb("KeywordFilter", 8, 111, 23, ["- keyword"], ["+ accept"], tfs=8.0)
nb("StatusFilter", 33, 111, 23, ["- completed"], ["+ accept"], tfs=8.0)
nb("CategoryFilter", 8, 131, 23, ["- category"], ["+ accept"], tfs=8.0)
nb("AndFilter", 33, 131, 23, ["- filters"], ["+ accept"], tfs=8.0)

# ---------- 左下：model ----------
pkg("model", 4, 152, 56, 66, color="#F0F4FF")
nb("Task", 8, 160, 48,
   ["- id : int", "- title / note : String", "- priority : Priority", "- dueDate / completed"],
   ["+ isOverdue()", "+ withCompleted(b)"], tfs=9.2)
nb("Priority", 8, 196, 48, ["HIGH / MEDIUM / LOW"], ["+ fromLabel(s)"],
   stereo="<<enumeration>>", kind="enum", tfs=9.2)

# ---------- 右上：storage ----------
pkg("storage", 134, 4, 74, 80, color="#F0FBF6")
nb("TaskRepository", 138, 12, 64, ["数据存取规范"], ["+ load() : List<Task>", "+ save(tasks)"],
   stereo="<<interface>>", kind="interface")
nb("JsonTaskRepository", 138, 38, 31, ["- file"], ["+ load", "+ save"], tfs=7.6)
nb("InMemoryTaskRepo", 171, 38, 31, ["- tasks"], ["+ load", "+ save"], tfs=7.6)
nb("JsonUtil", 138, 62, 64, ["零依赖 JSON 工具"], ["+ write(v) : String", "+ parse(t) : Object"],
   stereo="<<utility>>", kind="enum")

# ---------- 中部：service 条带 ----------
pkg("service", 64, 88, 144, 44, color="#F4F1FD")
nb("TaskService", 68, 96, 44,
   ["- tasks : List<Task>", "- repository", "- listeners : List"],
   ["+ addTask / updateTask", "+ remove / toggleComplete", "+ query(filter)", "+ statistics()"],
   tfs=9.2)
nb("TaskChangeListener", 116, 96, 40, ["观察者接口"], ["+ onTasksChanged()"],
   stereo="<<interface>>", kind="interface", tfs=8.4)
nb("TaskStats", 160, 96, 40, ["- allTasks"], ["+ getCompletionRate()", "+ getPriorityCounts()"],
   tfs=9.2)

# ---------- 下部：ui ----------
pkg("ui", 64, 136, 144, 62, color="#F0F4FF")
nb("MainFrame", 68, 144, 30, ["- service", "- 导航/工具栏"], ["+ onTasksChanged"], tfs=8.6)
nb("TaskListPanel", 102, 144, 30, ["- service"], ["+ applyFilter", "+ onTasksChanged"], tfs=8.4)
nb("TaskCardPanel", 136, 144, 30, ["- task : Task"], ["- paintComponent", "+ Callback"], tfs=8.4)
nb("StatsPanel", 170, 144, 30, ["- service"], ["- drawProgressRing", "+ onTasksChanged"], tfs=8.6)
nb("Main", 68, 168, 26, ["程序入口"], ["+ main(args)"], tfs=8.8)
nb("TaskEditorDialog", 98, 168, 34, ["- service", "- 表单组件"], ["- save()"], tfs=8.0)
nb("Theme", 136, 168, 26, ["配色 / 字体"], ["+ font()"], tfs=8.8)
nb("PillButton", 166, 168, 32, ["- hover / pressed"], ["+ onClick()"], tfs=8.8)

# ==================== 关系连线 ====================
# ---- exception 继承体系 ----
arrow("TaskValidationException", "TaskException", "inherit",
      fa=(0.5, 0.0), ta=(0.35, 1.0))
poly_arrow([edge("TaskStorageException", 1.0, 0.5), (58.6, edge("TaskStorageException", 0, 0.5)[1]),
            (58.6, edge("TaskException", 0, 0.5)[1] + 2), edge("TaskException", 1.0, 0.5, 0, 2)],
           "inherit")

# ---- filter 继承体系 ----
arrow("KeywordFilter", "TaskFilter", "inherit", fa=(0.5, 0.0), ta=(0.25, 1.0))
arrow("StatusFilter", "TaskFilter", "inherit", fa=(0.5, 0.0), ta=(0.62, 1.0))
poly_arrow([edge("CategoryFilter", 0.0, 0.5), (5.5, edge("CategoryFilter", 0, 0.5)[1]),
            (5.5, edge("TaskFilter", 0, 0.6)[1]), edge("TaskFilter", 0.0, 0.6)], "inherit")
poly_arrow([edge("AndFilter", 1.0, 0.5), (58.8, edge("AndFilter", 1, 0.5)[1]),
            (58.8, edge("TaskFilter", 1, 0.6)[1] + 1.5), edge("TaskFilter", 1.0, 0.6, 0, 1.5)],
           "inherit")

# ---- storage 内部 ----
arrow("JsonTaskRepository", "TaskRepository", "realize", fa=(0.5, 0.0), ta=(0.28, 1.0))
arrow("InMemoryTaskRepo", "TaskRepository", "realize", fa=(0.5, 0.0), ta=(0.78, 1.0))
arrow("JsonTaskRepository", "JsonUtil", "dep", fa=(0.5, 1.0), ta=(0.25, 0.0))

# ---- TaskService 相关 ----
arrow("TaskService", "TaskRepository", "assoc", "持久化",
      fa=(0.3, 0.0), ta=(0.0, 0.55), lpos=0.45, loff=(-5, -2))
poly_arrow([edge("TaskService", 0.05, 0.55), edge("TaskException", 1.0, 0.5)],
           "dep", "抛出业务异常", lseg=0, lpos=0.45, loff=(-2, -1.6))
arrow("TaskService", "TaskFilter", "dep", "多态筛选",
      fa=(0.0, 0.72), ta=(1.0, 0.42), lpos=0.3, loff=(-1.5, -2.2))
arrow("TaskService", "TaskChangeListener", "assoc", "通知",
      fa=(1.0, 0.3), ta=(0.0, 0.3), loff=(0, -3.2))
arrow("TaskService", "TaskStats", "dep", "统计",
      fa=(1.0, 0.95), ta=(0.0, 1.0), lpos=0.5, loff=(0, 2.4))

# ---- 界面实现观察者 ----
arrow("TaskListPanel", "TaskChangeListener", "realize",
      fa=(0.5, 0.0), ta=(0.32, 1.0))
arrow("StatsPanel", "TaskChangeListener", "realize",
      fa=(0.25, 0.0), ta=(0.85, 1.0), rad=-0.12)

# ---- 界面之间的组合 / 依赖 ----
diamond_link("MainFrame", "TaskListPanel", fa=(1.0, 0.4), ta=(0.0, 0.4))
ax.text(99.5, edge("MainFrame", 1, 0.4)[1] - 2.2, "组合", fontsize=7.8, ha="center",
        va="center", color="#5A6280", zorder=6,
        bbox=dict(boxstyle="round,pad=0.15", fc="white", ec="none", alpha=0.9))
arrow("Main", "MainFrame", "dep", "启动", fa=(0.5, 0.0), ta=(0.4, 1.0), loff=(-4.5, 0))
arrow("MainFrame", "TaskEditorDialog", "dep", "打开",
      fa=(1.0, 0.9), ta=(0.25, 0.0), loff=(4, -1))
arrow("TaskListPanel", "TaskCardPanel", "assoc", "生成",
      fa=(1.0, 0.4), ta=(0.0, 0.4), loff=(0, -1.6))
poly_arrow([edge("TaskCardPanel", 0.5, 1.0), (151, 167), (62, 167), edge("Task", 1.0, 0.45)],
           "dep", "展示任务数据", lseg=1, lpos=0.55)
arrow("Task", "Priority", "assoc", "优先级", fa=(0.5, 1.0), ta=(0.5, 0.0), loff=(7, 0))

# ==================== 图例与标题 ====================
ly = 220
items = [("inherit", "继承"), ("realize", "实现接口"), ("assoc", "关联 / 组合"), ("dep", "依赖")]
x0 = 66
for kind, txt in items:
    p1, p2 = (x0, ly), (x0 + 13, ly)
    ls, ms = _style(kind)
    ax.add_patch(FancyArrowPatch(p1, p2, arrowstyle="-|>", mutation_scale=ms, color=INK,
                                 lw=1.15, linestyle=ls, zorder=3))
    ax.text(x0 + 15.5, ly, txt, fontsize=8.6, va="center", color=INK, zorder=3)
    x0 += 34
ax.text(106, 227, "图 1  「To-Do List 任务清单管理系统」UML 类图",
        fontsize=13, fontweight="bold", ha="center", color=INK)

plt.savefig("docs/uml/uml_class_diagram.png", bbox_inches="tight", facecolor="white", pad_inches=0.15)
print("已生成 docs/uml/uml_class_diagram.png")
