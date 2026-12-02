@echo off
rem ============================================================================
rem  Plume / Yu Ji - remove the .md "Open with" entry written by
rem  associate-windows.cmd (current user only).
rem
rem  Symmetric undo (design D16):
rem    - deletes HKCU\Software\Classes\Plume.md (whole ProgID tree)
rem    - deletes only the Plume.md value from .md\OpenWithProgids
rem    - restores the .md default value saved by the app, or removes it when the
rem      app created it (i.e. the extension had no default before)
rem    - deletes Applications\Plume.exe only when it still points at this exe
rem
rem  It never touches FileExts\.md\UserChoice and never "unclaims" a default
rem  program the user picked in Windows Settings.
rem
rem  Usage:
rem    unassociate-windows.cmd              interactive, asks before writing
rem    unassociate-windows.cmd /y           no prompt
rem    unassociate-windows.cmd /dry-run     print the exact reg.exe commands only
rem ============================================================================
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul 2>nul

set "SCRIPT_DIR=%~dp0"
set "APP=%SCRIPT_DIR%Plume.exe"
set "REPORT=%TEMP%\plume-unassoc-%RANDOM%-%RANDOM%.txt"
set "MODE=--unassociate"
set "NONINTERACTIVE=0"

:parse
if "%~1"=="" goto parsed
if /i "%~1"=="/y"        ( set "NONINTERACTIVE=1" & shift & goto parse )
if /i "%~1"=="--yes"     ( set "NONINTERACTIVE=1" & shift & goto parse )
if /i "%~1"=="/dry-run"  ( set "MODE=--unassociate --dry-run" & shift & goto parse )
if /i "%~1"=="/status"   ( set "MODE=--status" & shift & goto parse )
if /i "%~1"=="-h"        goto usage
if /i "%~1"=="--help"    goto usage
echo Unknown option: %~1
goto usage

:parsed
if not exist "%APP%" (
    echo [ERROR] Plume.exe was not found next to this script:
    echo         %APP%
    exit /b 2
)

if not "%NONINTERACTIVE%"=="1" (
    echo.
    echo Plume will remove its "Open with" registration for .md files from the
    echo current Windows user. Existing notes and your system default program
    echo are not affected.
    echo.
    set "ANSWER=Y"
    set /p "ANSWER=Remove the registration? [Y/n] "
    if /i "!ANSWER!"=="n" goto cancelled
    if /i "!ANSWER!"=="no" goto cancelled
    echo.
)

if exist "%REPORT%" del /q "%REPORT%" >nul 2>nul
start "" /b "%APP%" %MODE% --report "%REPORT%"

set /a TRIES=0
:wait
if exist "%REPORT%" goto show
set /a TRIES+=1
if !TRIES! GEQ 90 goto timeout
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
del /q "%REPORT%" >nul 2>nul
exit /b 3

:cancelled
echo Cancelled - nothing was changed.
exit /b 1

:usage
echo.
echo Usage: unassociate-windows.cmd [option]
echo   (no option)  remove the registration and ask for confirmation
echo   /y           remove without asking
echo   /dry-run     print the registry commands that would run
echo   /status      print the current registration state
echo.
exit /b 2
