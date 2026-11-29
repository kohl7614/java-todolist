@echo off
rem To-Do List 任务清单管理系统 —— Windows 一键编译运行脚本
chcp 65001 >nul
cd /d "%~dp0"

echo ==^> 正在编译（javac -encoding UTF-8）...
if exist bin rmdir /s /q bin
mkdir bin
dir /s /b src\*.java > sources.txt
javac -encoding UTF-8 -d bin @sources.txt
if errorlevel 1 (
    echo 编译失败：请确认已安装 JDK 8 或更高版本（java -version）。
    pause
    exit /b 1
)
del sources.txt

echo ==^> 编译成功，正在启动程序...
java -cp bin todolist.Main
pause
