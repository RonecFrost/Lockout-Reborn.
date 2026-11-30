@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "& { try { & '.\build.ps1' } catch { Write-Error $_; exit 1 } } *>&1 | Tee-Object -FilePath '.\build-log.txt'; if (-not $?) { exit 1 }"
echo.
if exist "build\libs\lockout-reborn-0.2.2.jar" (echo Check build\libs for your mod JAR.) else (echo No JAR produced. Review build-log.txt.)
pause
