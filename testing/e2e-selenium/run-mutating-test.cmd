@echo off
set BASE_URL=%1
if "%BASE_URL%"=="" set BASE_URL=http://localhost:5173
set LOCK_USER=%2

if "%LOCK_USER%"=="" (
    call ..\..\backend\mvnw.cmd test -DbaseUrl=%BASE_URL% -Dgroups=mutating -DdebuggerAddress=127.0.0.1:9222
) else (
    call ..\..\backend\mvnw.cmd test -DbaseUrl=%BASE_URL% -Dgroups=mutating -DdebuggerAddress=127.0.0.1:9222 -DtestLockUserHandle=%LOCK_USER%
)
set TEST_EXIT=%ERRORLEVEL%
call "%~dp0generate-html-report.cmd"
exit /b %TEST_EXIT%
