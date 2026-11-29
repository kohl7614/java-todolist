#!/bin/bash
# To-Do List 任务清单管理系统 —— macOS / Linux 一键编译运行脚本
cd "$(dirname "$0")"

echo "==> 正在编译（javac -encoding UTF-8）..."
rm -rf bin
mkdir -p bin
find src -name "*.java" > /tmp/todolist_sources.txt
if ! javac -encoding UTF-8 -d bin @/tmp/todolist_sources.txt; then
    echo "编译失败：请确认已安装 JDK 8 或更高版本（java -version）。"
    read -p "按回车键退出..."
    exit 1
fi

echo "==> 编译成功，正在启动程序..."
java -cp bin todolist.Main
