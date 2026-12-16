@echo off
pushd "%~dp0"
call ..\..\backend\mvnw.cmd -q surefire-report:report-only
if exist "src\site\resources\css\site.css" if exist "target\reports\css" (
    copy /Y "src\site\resources\css\site.css" "target\reports\css\site.css" >nul
)
if exist "target\reports\surefire.html" (
    echo [HTML Report] %~dp0target\reports\surefire.html
)
popd
