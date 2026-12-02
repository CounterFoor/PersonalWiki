@echo off
rem ============================================================================
rem  Plume / Yu Ji - register .md "Open with" entry for the CURRENT USER only.
rem
rem  This script is a thin forwarder (design D17): the real registry work lives in
rem  the application (Plume.exe --associate), so the portable build and the
rem  installer build always write exactly the same keys:
rem
rem    HKCU\Software\Classes\Plume.md
rem    HKCU\Software\Classes\Plume.md\DefaultIcon
rem    HKCU\Software\Classes\Plume.md\shell\open\command
rem    HKCU\Software\Classes\.md\OpenWithProgids  (value name: Plume.md)
rem    HKCU\Software\Classes\.md                  (default value, only when empty)
rem    HKCU\Software\Classes\Applications\Plume.exe\shell\open\command
rem
rem  It never touches FileExts\.md\UserChoice (hash-protected since Windows 8)
rem  and never changes the system default handler behind the user's back.
rem
rem  Usage:
rem    associate-windows.cmd              interactive, asks before writing
rem    associate-windows.cmd /y           no prompt (for scripts / unattended)
rem    associate-windows.cmd /dry-run     print the exact reg.exe commands only
rem    associate-windows.cmd /status      show what is currently registered
rem ============================================================================
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul 2>nul

set "SCRIPT_DIR=%~dp0"
set "APP=%SCRIPT_DIR%Plume.exe"
set "REPORT=%TEMP%\plume-assoc-%RANDOM%-%RANDOM%.txt"
set "MODE=--associate"
set "NONINTERACTIVE=0"

:parse
if "%~1"=="" goto parsed
if /i "%~1"=="/y"          ( set "NONINTERACTIVE=1" & shift & goto parse )
if /i "%~1"=="--yes"       ( set "NONINTERACTIVE=1" & shift & goto parse )
if /i "%~1"=="/dry-run"    ( set "MODE=--associate --dry-run" & shift & goto parse )
if /i "%~1"=="/status"     ( set "MODE=--status" & shift & goto parse )
if /i "%~1"=="-h"          goto usage
if /i "%~1"=="--help"      goto usage
echo Unknown option: %~1
goto usage

:parsed
if not exist "%APP%" (
    echo [ERROR] Plume.exe was not found next to this script:
    echo         %APP%
    echo         Copy this script into the folder that contains Plume.exe.
    exit /b 2
)

if "%MODE%"=="--status" goto run
if "%MODE%"=="--associate --dry-run" goto run

if "%NONINTERACTIVE%"=="1" goto run
echo.
echo Plume will register itself as an "Open with" handler for .md files
echo for the current Windows user (HKCU only, no administrator rights needed).
echo The system default program for .md will NOT be changed.
echo.
set "ANSWER=Y"
set /p "ANSWER=Continue? [Y/n] "
if /i "!ANSWER!"=="n" goto cancelled
if /i "!ANSWER!"=="no" goto cancelled
echo.

:run
if exist "%REPORT%" del /q "%REPORT%" >nul 2>nul
rem The jpackage launcher is a GUI-subsystem binary: it has no console of its
rem own, so the app writes its report to the file passed via --report and this
rem script waits for that file. That is why we do not parse stdout here.
start "" /b "%APP%" %MODE% --report "%REPORT%"

set /a TRIES=0
:wait
if exist "%REPORT%" goto show
set /a TRIES+=1
if !TRIES! GEQ 90 goto timeout
rem ~1 second sleep without relying on TIMEOUT (which needs a console).
ping -n 2 127.0.0.1 >nul 2>nul
goto wait

:show
type "%REPORT%"
del /q "%REPORT%" >nul 2>nul
echo.
if not "%NONINTERACTIVE%"=="1" pause
exit /b 0

:timeout
echo [ERROR] Plume did not produce a report within 90 seconds.
echo         Nothing was changed if this was a dry-run.
echo         Try running Plume.exe directly from this folder to see the problem.
del /q "%REPORT%" >nul 2>nul
exit /b 3

:cancelled
echo Cancelled - nothing was changed.
exit /b 1

:usage
echo.
echo Usage: associate-windows.cmd [option]
echo   (no option)  register .md and ask for confirmation
echo   /y           register without asking
echo   /dry-run     print the registry commands that would run
echo   /status      print the current registration state
echo.
exit /b 2
