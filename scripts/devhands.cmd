@echo off
rem devhands CLI (Windows). Java 8 필요.
rem DevEye 라이브러리가 없으면 플러그인 JAR 에서 꺼내고, 빌드된 jar 가 없을 때만 Maven 으로 빌드한다.
rem picocli 는 target\lib 에 있으면 그것을 쓴다 (인터넷 없는 PC 용).
setlocal EnableExtensions EnableDelayedExpansion
for %%I in ("%~dp0..") do set "ROOT=%%~fI"

if not exist "%ROOT%\libs\extracted\*.jar" (
  call "%~dp0extract-deveye-libs.cmd" 1>&2 || exit /b 2
)

set "JAR="
for %%J in ("%ROOT%\target\devhands-*.jar") do (
  echo %%~nxJ| findstr /i /c:"-sources" >nul || set "JAR=%%~fJ"
)
if not defined JAR (
  pushd "%ROOT%"
  call mvn -q -DskipTests package 1>&2 || (popd & exit /b 2)
  popd
  for %%J in ("%ROOT%\target\devhands-*.jar") do set "JAR=%%~fJ"
)

set "PICOCLI=%ROOT%\target\lib\picocli-4.7.6.jar"
if not exist "%PICOCLI%" set "PICOCLI=%USERPROFILE%\.m2\repository\info\picocli\picocli\4.7.6\picocli-4.7.6.jar"
if not exist "%PICOCLI%" (
  pushd "%ROOT%"
  call mvn -q dependency:copy-dependencies -DincludeArtifactIds=picocli -DoutputDirectory=target/lib 1>&2 || (popd & exit /b 2)
  popd
  set "PICOCLI=%ROOT%\target\lib\picocli-4.7.6.jar"
)

rem slf4j-log4j12 는 logback 과 겹쳐 뺀다 (log4j 없음)
set "CP=%JAR%;%PICOCLI%"
for %%J in ("%ROOT%\libs\extracted\*.jar") do (
  echo %%~nxJ| findstr /b /i "slf4j-log4j12-" >nul || set "CP=!CP!;%%~fJ"
)
java -cp "%CP%" devhands.Main %*
exit /b %ERRORLEVEL%
