#!/bin/bash
# To-Do List 任务清单管理系统 —— macOS / Linux 一键编译运行脚本
cd "$(dirname "$0")"

echo "==> 正在用 Maven 编译、测试并打包..."
if ! mvn -q package; then
    echo "构建失败：请确认已安装 JDK 8 或更高版本以及 Maven（mvn -version）。"
    read -p "按回车键退出..."
    exit 1
fi

echo "==> 构建成功，正在启动程序..."
java -jar target/easytodo-2.3.0.jar
