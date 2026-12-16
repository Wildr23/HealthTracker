<#
.SYNOPSIS
    Збірка APK, встановлення на телефон через ADB та push змін у Git.
.EXAMPLE
    .\deploy.ps1 -Message "feat: active 5-min vitamin reminders"
.EXAMPLE
    .\deploy.ps1 -SkipTests -Message "wip: quick phone install"
.EXAMPLE
    .\deploy.ps1 -SkipGit
#>
[CmdletBinding()]
param(
    [string]$Message = "",
    [switch]$SkipTests,
    [switch]$SkipInstall,
    [switch]$SkipGit,
    [switch]$Release,
    [switch]$NoLaunch,
    [string]$Device = ""
)

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

# Use ASCII Gradle home inside repo to avoid non-ASCII Windows username path issues
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot ".gradle_home"

function Write-Step([string]$Text) {
    Write-Host ""
    Write-Host "==> $Text" -ForegroundColor Cyan
}

function Resolve-AdbPath {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }

    $localPropsPath = Join-Path $PSScriptRoot "local.properties"
    if (Test-Path $localPropsPath) {
        $sdkLine = Get-Content $localPropsPath | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
        if ($sdkLine) {
            $rawDir = ($sdkLine -split '=', 2)[1].Trim()
            $sdkDir = $rawDir -replace '\\:', ':' -replace '\\\\', '\'
            $candidate = Join-Path $sdkDir "platform-tools\adb.exe"
            if (Test-Path $candidate) {
                return $candidate
            }
        }
    }

    $fallbacks = @(
        "B:\android-sdk\platform-tools\adb.exe"
    )
    if ($env:ANDROID_HOME) {
        $fallbacks += (Join-Path $env:ANDROID_HOME "platform-tools\adb.exe")
    }
    if ($env:ANDROID_SDK_ROOT) {
        $fallbacks += (Join-Path $env:ANDROID_SDK_ROOT "platform-tools\adb.exe")
    }

    foreach ($path in $fallbacks) {
        if (Test-Path $path) {
            return $path
        }
    }

    return $null
}

# 1. Unit tests
if (-not $SkipTests) {
    Write-Step "Запуск unit-тестів (testDebugUnitTest)"
    & .\gradlew.bat testDebugUnitTest --no-daemon
    if ($LASTEXITCODE -ne 0) {
        throw "Unit-тести не пройшли (код $LASTEXITCODE). Встановлення та push скасовано."
    }
}

# 2. Build & install via ADB
if (-not $SkipInstall) {
    $gradleTask = if ($Release) { "assembleRelease" } else { "assembleDebug" }
    $apkRelPath = if ($Release) {
        "app\build\outputs\apk\release\app-release.apk"
    } else {
        "app\build\outputs\apk\debug\app-debug.apk"
    }
    $apkPath = Join-Path $PSScriptRoot $apkRelPath

    Write-Step "Збірка APK ($gradleTask)"
    & .\gradlew.bat $gradleTask --no-daemon
    if ($LASTEXITCODE -ne 0) {
        throw "Помилка збірки $gradleTask (код $LASTEXITCODE)."
    }
    if (-not (Test-Path $apkPath)) {
        throw "APK не знайдено за шляхом: $apkPath"
    }

    $adb = Resolve-AdbPath
    if (-not $adb) {
        throw "Не знайдено adb.exe. Перевір sdk.dir у local.properties або додай platform-tools у PATH."
    }

    Write-Step "Пошук підключеного телефону через ADB"
    $rawDevices = & $adb devices
    if ($LASTEXITCODE -ne 0) {
        throw "Не вдалося виконати 'adb devices'."
    }

    $deviceLines = $rawDevices | Where-Object { $_ -match '^\S+\s+(device|unauthorized|offline)\s*$' }
    $onlineDevices = @()
    $problemDevices = @()

    foreach ($line in $deviceLines) {
        if ($line -match '^(\S+)\s+(\S+)\s*$') {
            $serial = $matches[1]
            $state = $matches[2]
            if ($state -eq "device") {
                $onlineDevices += $serial
            } else {
                $problemDevices += "$serial ($state)"
            }
        }
    }

    if ($onlineDevices.Count -eq 0) {
        $hint = if ($problemDevices.Count -gt 0) {
            "Знайдено пристрої зі статусом: $($problemDevices -join ', '). Підтверди USB debugging на екрані телефону."
        } else {
            "Телефон не знайдено. Підключи USB-кабель (або adb connect) та увімкни USB debugging."
        }
        throw $hint
    }

    $targetSerial = $Device
    if ([string]::IsNullOrWhiteSpace($targetSerial)) {
        if ($onlineDevices.Count -gt 1) {
            throw "Підключено кілька пристроїв: $($onlineDevices -join ', '). Передай потрібний через -Device <serial>."
        }
        $targetSerial = $onlineDevices[0]
    } elseif ($onlineDevices -notcontains $targetSerial) {
        throw "Пристрій '$targetSerial' не знайдено серед активних: $($onlineDevices -join ', ')."
    }

    Write-Step "Встановлення APK на $targetSerial"
    $installOutput = & $adb -s $targetSerial install -r -d $apkPath 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Повторна спроба без прапора -d..." -ForegroundColor Yellow
        $installOutput = & $adb -s $targetSerial install -r $apkPath 2>&1
        if ($LASTEXITCODE -ne 0) {
            $installOutput | ForEach-Object { Write-Host $_ }
            throw "Помилка adb install (код $LASTEXITCODE)."
        }
    }
    $installOutput | ForEach-Object { Write-Host $_ }

    if (-not $NoLaunch) {
        Write-Step "Запуск додатку на $targetSerial"
        & $adb -s $targetSerial shell am start -n "com.gymtracker.app/.MainActivity"
        if ($LASTEXITCODE -ne 0) {
            Write-Warning "APK встановлено, але не вдалося автоматично запустити MainActivity."
        }
    }
}

# 3. Git commit & push
if (-not $SkipGit) {
    Write-Step "Перевірка Git та push"
    $statusLines = & git status --short
    if ($LASTEXITCODE -ne 0) {
        throw "Не вдалося виконати git status."
    }

    if ($statusLines) {
        Write-Host "Змінені файли:" -ForegroundColor Yellow
        $statusLines | ForEach-Object { Write-Host "  $_" }

        $trackedSecrets = & git ls-files local.properties
        if ($trackedSecrets) {
            throw "УВАГА: local.properties відстежується Git! Прибери його з індексу перед push."
        }

        if ([string]::IsNullOrWhiteSpace($Message)) {
            $Message = Read-Host "Введи повідомлення коміту (Commit message)"
        }
        if ([string]::IsNullOrWhiteSpace($Message)) {
            throw "Повідомлення коміту порожнє. Push скасовано."
        }

        & git add -A
        if ($LASTEXITCODE -ne 0) {
            throw "Помилка git add -A."
        }

        & git commit -m $Message
        if ($LASTEXITCODE -ne 0) {
            throw "Помилка git commit."
        }
    } else {
        Write-Host "Немає незбережених змін у робочому дереві — коміт пропускаємо." -ForegroundColor Gray
    }

    $branch = (& git rev-parse --abbrev-ref HEAD).Trim()
    if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($branch)) {
        throw "Не вдалося визначити поточну гілку Git."
    }

    Write-Step "Push у origin/$branch"
    & git push origin $branch
    if ($LASTEXITCODE -ne 0) {
        throw "Помилка git push origin $branch (код $LASTEXITCODE)."
    }
}

Write-Host ""
Write-Host "Готово!" -ForegroundColor Green
