# Helper to install Smart Store APK to connected Android device
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) {
    $adb = "adb"
}

Write-Host "==============================================" -ForegroundColor Cyan
Write-Host " Checking connected Android devices via ADB..." -ForegroundColor Cyan
Write-Host "==============================================" -ForegroundColor Cyan
& $adb devices

Write-Host "`nInstalling SmartStore.apk to your phone..." -ForegroundColor Green
& $adb install -r SmartStore.apk
