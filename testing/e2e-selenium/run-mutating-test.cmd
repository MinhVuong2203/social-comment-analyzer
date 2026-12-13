@echo off
set BASE_URL=%1
if "%BASE_URL%"=="" set BASE_URL=http://localhost:5173
set LOCK_USER=%2

if "%LOCK_USER%"=="" (
    ..\..\backend\mvnw.cmd test -DbaseUrl=%BASE_URL% -Dgroups=mutating -DdebuggerAddress=127.0.0.1:9222
) else (
    ..\..\backend\mvnw.cmd test -DbaseUrl=%BASE_URL% -Dgroups=mutating -DdebuggerAddress=127.0.0.1:9222 -DtestLockUserHandle=%LOCK_USER%
)
