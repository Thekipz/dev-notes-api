@echo off
setlocal enabledelayedexpansion

where mvn >nul 2>nul
if %ERRORLEVEL%==0 (
  call mvn %*
  exit /b !ERRORLEVEL!
)

for /f "delims=" %%i in ('dir /b /s "%USERPROFILE%\.m2\wrapper\dists\mvn.cmd" 2^>nul') do (
  call "%%i" %*
  exit /b !ERRORLEVEL!
)

echo Maven was not found on PATH or in %USERPROFILE%\.m2\wrapper\dists.
echo Please install Apache Maven or configure maven-wrapper.
exit /b 1
