@REM ----------------------------------------------------------------------------
@REM Maven Wrapper for Windows (CMD)
@REM ----------------------------------------------------------------------------
@echo off
setlocal

where mvn >nul 2>&1
if %ERRORLEVEL% equ 0 (
    mvn %*
    exit /b %ERRORLEVEL%
)

if exist "C:\Program Files\apache-maven-3.9.11\bin\mvn.cmd" (
    "C:\Program Files\apache-maven-3.9.11\bin\mvn.cmd" %*
    exit /b %ERRORLEVEL%
)

if exist "C:\Program Files\apache-maven-3.9.9\bin\mvn.cmd" (
    "C:\Program Files\apache-maven-3.9.9\bin\mvn.cmd" %*
    exit /b %ERRORLEVEL%
)

echo [ERROR] Maven not found on PATH or at C:\Program Files\apache-maven-3.9.11\bin\mvn.cmd
exit /b 1
