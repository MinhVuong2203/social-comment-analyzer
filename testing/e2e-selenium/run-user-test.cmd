@echo off
set BASE_URL=%1
if "%BASE_URL%"=="" set BASE_URL=https://extension-threads-analyze-production.up.railway.app

call ..\..\backend\mvnw.cmd test -DbaseUrl=%BASE_URL% -DdebuggerAddress=127.0.0.1:9222 -Dgroups=user-auth -DexcludedGroups=mutating
set TEST_EXIT=%ERRORLEVEL%
call "%~dp0generate-html-report.cmd"
exit /b %TEST_EXIT%
