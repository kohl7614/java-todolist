@echo off
rem To-Do List 任务清单管理系统 —— Windows 一键编译运行脚本
chcp 65001 >nul
cd /d "%~dp0"

echo ==^> 正在用 Maven 编译、测试并打包...
call mvn -q package
if errorlevel 1 (
    echo 构建失败：请确认已安装 JDK 8 或更高版本以及 Maven（mvn -version）。
    pause
    exit /b 1
)

echo ==^> 构建成功，正在启动程序...
java -jar target\easytodo-2.0.0.jar
pause
