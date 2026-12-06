@echo off
echo Dang mo Chrome che do E2E (port 9222)...
start "" "C:\Program Files\Google\Chrome\Application\chrome.exe" --remote-debugging-port=9222 --user-data-dir="%TEMP%\chrome-e2e-profile" --disable-extensions --no-first-run --no-default-browser-check "https://extension-threads-analyze-production.up.railway.app"
if errorlevel 1 (
    start "" chrome --remote-debugging-port=9222 --user-data-dir="%TEMP%\chrome-e2e-profile" --disable-extensions --no-first-run --no-default-browser-check "https://extension-threads-analyze-production.up.railway.app"
)
