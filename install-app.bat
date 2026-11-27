@echo off
echo ==============================================
echo  Installing Smart Store APK to Connected Phone
echo ==============================================
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" (
    set "ADB=adb"
)
"%ADB%" devices
echo.
echo Installing SmartStore.apk...
"%ADB%" install -r SmartStore.apk
echo.
if %ERRORLEVEL% EQU 0 (
    echo ==============================================
    echo  SUCCESS! Smart Store installed on your phone.
    echo ==============================================
) else (
    echo ==============================================
    echo  Installation failed or no phone connected.
    echo  Make sure USB Debugging is ON in phone settings.
    echo ==============================================
)
pause
