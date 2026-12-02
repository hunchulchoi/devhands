@echo off
rem DevEye 플러그인 JAR(libs\com.deveye.plugin_*.jar) 안의 lib\*.jar 를 libs\extracted 로 꺼낸다.
rem Windows 10 이상의 tar 를 쓴다.
setlocal EnableExtensions
for %%I in ("%~dp0..") do set "ROOT=%%~fI"
set "PLUGIN="
for %%J in ("%ROOT%\libs\com.deveye.plugin_*.jar") do set "PLUGIN=%%~fJ"
if not defined PLUGIN (
  echo libs\com.deveye.plugin_*.jar not found 1>&2
  exit /b 2
)
set "OUT=%ROOT%\libs\extracted"
if exist "%OUT%" rmdir /s /q "%OUT%"
mkdir "%OUT%\tmp"
tar -xf "%PLUGIN%" -C "%OUT%\tmp" lib || exit /b 2
move /y "%OUT%\tmp\lib\*.jar" "%OUT%\" >nul
rmdir /s /q "%OUT%\tmp"
dir /b "%OUT%"
