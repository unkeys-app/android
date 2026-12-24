param(
    [switch]$Build,
    [string]$Tag = ""
)

$ErrorActionPreference = "Stop"

$ghCmd = Get-Command gh -ErrorAction SilentlyContinue
$gh = if ($ghCmd) { $ghCmd.Source } elseif (Test-Path "C:\Program Files\GitHub CLI\gh.exe") { "C:\Program Files\GitHub CLI\gh.exe" } else { throw "GitHub CLI (gh) not found. Install it with: winget install GitHub.cli" }

if ($Build) {
    $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
    & .\gradlew.bat assembleRelease --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
}

$apk = "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path $apk)) {
    throw "APK not found at $apk. Run .\publish-apk.ps1 -Build first."
}

$gradleText = Get-Content "app\build.gradle.kts" -Raw
$versionMatch = [regex]::Match($gradleText, 'versionName\s*=\s*"([^"]+)"')
$versionName = if ($versionMatch.Success) { $versionMatch.Groups[1].Value } else { Get-Date -Format "yyyyMMdd-HHmm" }
if (-not $Tag) {
    $Tag = "v$versionName"
}

$assetName = "unkeys-$versionName.apk"
$stagedApk = Join-Path (Split-Path $apk -Parent) $assetName
Copy-Item $apk $stagedApk -Force

$releaseExists = $false
$prevEap = $ErrorActionPreference
$ErrorActionPreference = "Continue"
& $gh release view $Tag 1>$null 2>$null
if ($LASTEXITCODE -eq 0) {
    $releaseExists = $true
}
$ErrorActionPreference = $prevEap

$nowStr = Get-Date -Format 'yyyy-MM-dd HH:mm'
if (-not $releaseExists) {
    $title = "unKeys $Tag"
    $notes = "Release APK $versionName built on $nowStr (arm64-v8a)."
    & $gh release create $Tag $stagedApk --title $title --notes $notes --latest
} else {
    & $gh release upload $Tag $stagedApk --clobber
    & $gh release edit $Tag --title "unKeys $Tag" --notes "Release APK $versionName updated on $nowStr (arm64-v8a)." --latest
}

if ($LASTEXITCODE -ne 0) {
    throw "Failed to upload APK to GitHub Release"
}

Write-Host ""
Write-Host "APK uploaded successfully!" -ForegroundColor Green
Write-Host "Release page:"
Write-Host "https://github.com/unkeys-app/android/releases/tag/$Tag" -ForegroundColor Cyan
Write-Host "Direct asset link:"
Write-Host "https://github.com/unkeys-app/android/releases/download/$Tag/$assetName" -ForegroundColor Cyan
