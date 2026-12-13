@echo off
set BASE_URL=%1
if "%BASE_URL%"=="" set BASE_URL=https://extension-threads-analyze-production.up.railway.app

..\..\backend\mvnw.cmd test -DbaseUrl=%BASE_URL% -DexcludedGroups="user-auth,mutating"
