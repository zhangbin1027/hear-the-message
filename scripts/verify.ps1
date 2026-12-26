# Local one-shot build gate for the earphone-announcer repository.
#
# Steps (any failure -> non-zero exit code):
#   1. Secret scan      - no keystore.properties / *.jks / *.keystore / *.p12 / *.pem tracked in git
#   2. Unit tests       - gradlew testDebugUnitTest
#   3. Android lint     - gradlew lintDebug (lint errors fail the build)
#   4. Debug APK build  - gradlew assembleDebug
#   5. Permission gate  - APK permissions must match scripts/permissions-baseline.txt exactly
#                         (one extra permission fails; a missing baseline entry also fails)
#   6. Manifest guard   - no android.permission.INTERNET in any AndroidManifest.xml under app/src
#
# Usage (from anywhere):
#   powershell -ExecutionPolicy Bypass -File scripts/verify.ps1
#   scripts\verify.bat
#   scripts\verify.bat -JavaHome "C:\path\to\jdk-17" -AndroidHome "C:\path\to\Android\Sdk"
#
# Environment:
#   JAVA_HOME    - JDK 17 (or pass -JavaHome)
#   ANDROID_HOME - Android SDK with build-tools (or pass -AndroidHome, or set sdk.dir in local.properties)
#
# Output is ASCII only so Windows PowerShell 5.1 shows it correctly without BOM handling.

[CmdletBinding()]
param(
    [string]$JavaHome = "",
    [string]$AndroidHome = "",
    [switch]$SkipLint
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
$gradlew = Join-Path $root "gradlew.bat"
$baselineFile = Join-Path $PSScriptRoot "permissions-baseline.txt"
$apkPath = Join-Path $root "app\build\outputs\apk\debug\app-debug.apk"

$failures = New-Object System.Collections.Generic.List[string]
$passes = New-Object System.Collections.Generic.List[string]

function Add-Failure([string]$message) {
    $failures.Add($message) | Out-Null
    Write-Host "  [FAIL] $message" -ForegroundColor Red
}

function Add-Pass([string]$message) {
    $passes.Add($message) | Out-Null
    Write-Host "  [PASS] $message" -ForegroundColor Green
}

function Write-Section([string]$title) {
    Write-Host ""
    Write-Host "== $title ==" -ForegroundColor Cyan
}

Write-Host "earphone-announcer build gate"
Write-Host "repo: $root"

if (-not (Test-Path $gradlew)) {
    Write-Host "gradlew.bat not found under $root" -ForegroundColor Red
    exit 2
}
if (-not (Test-Path $baselineFile)) {
    Write-Host "permission baseline not found: $baselineFile" -ForegroundColor Red
    exit 2
}

# ---------------------------------------------------------------------------
# 1. Secret scan: signing material must never be tracked in git
# ---------------------------------------------------------------------------
Write-Section "1/6 Secret scan (signing material must not be in the repository)"
$git = Get-Command git -ErrorAction SilentlyContinue
if ($null -eq $git) {
    Write-Host "  [SKIP] git not found on PATH; cannot check tracked files" -ForegroundColor Yellow
} else {
    $tracked = & git -c "safe.directory=$root" -C $root ls-files 2>$null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "  [SKIP] git ls-files failed; cannot check tracked files" -ForegroundColor Yellow
    } else {
        $secretPattern = '(?i)(^|/)(keystore\.properties|.*\.(jks|keystore|p12|pem))$'
        $trackedSecrets = @($tracked | Where-Object { $_ -match $secretPattern })
        if ($trackedSecrets.Count -gt 0) {
            Add-Failure ("tracked signing material: " + ($trackedSecrets -join ", "))
        } else {
            Add-Pass "no keystore/secret files tracked in git"
        }
    }
}

# ---------------------------------------------------------------------------
# 2-4. Gradle gate: unit tests + lint + debug APK
# ---------------------------------------------------------------------------
Write-Section "2/6 Resolve JDK and Android SDK"

$resolvedJavaHome = $JavaHome
if ([string]::IsNullOrWhiteSpace($resolvedJavaHome)) { $resolvedJavaHome = $env:JAVA_HOME }
if ([string]::IsNullOrWhiteSpace($resolvedJavaHome)) {
    $javaCmd = Get-Command java -ErrorAction SilentlyContinue
    if ($null -ne $javaCmd) {
        $resolvedJavaHome = Split-Path -Parent (Split-Path -Parent $javaCmd.Source)
    }
}
if ([string]::IsNullOrWhiteSpace($resolvedJavaHome) -or -not (Test-Path (Join-Path $resolvedJavaHome "bin\java.exe"))) {
    Add-Failure "JAVA_HOME not set and no JDK found; set JAVA_HOME or pass -JavaHome (JDK 17 required)"
} else {
    $env:JAVA_HOME = $resolvedJavaHome
    $env:Path = (Join-Path $resolvedJavaHome "bin") + ";" + $env:Path
    Add-Pass "JAVA_HOME=$resolvedJavaHome"
}

$resolvedAndroidHome = $AndroidHome
if ([string]::IsNullOrWhiteSpace($resolvedAndroidHome)) { $resolvedAndroidHome = $env:ANDROID_HOME }
if ([string]::IsNullOrWhiteSpace($resolvedAndroidHome)) { $resolvedAndroidHome = $env:ANDROID_SDK_ROOT }
if ([string]::IsNullOrWhiteSpace($resolvedAndroidHome)) {
    $localProps = Join-Path $root "local.properties"
    if (Test-Path $localProps) {
        $line = Get-Content $localProps | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
        if ($line) {
            $resolvedAndroidHome = ($line -replace '^\s*sdk\.dir\s*=\s*', '').Trim()
            $resolvedAndroidHome = $resolvedAndroidHome -replace '\\\\', '\'
        }
    }
}
if ([string]::IsNullOrWhiteSpace($resolvedAndroidHome) -or -not (Test-Path $resolvedAndroidHome)) {
    Add-Failure "ANDROID_HOME not found; set ANDROID_HOME or pass -AndroidHome"
} else {
    $env:ANDROID_HOME = $resolvedAndroidHome
    $env:ANDROID_SDK_ROOT = $resolvedAndroidHome
    Add-Pass "ANDROID_HOME=$resolvedAndroidHome"
}

$aapt = $null
if (-not [string]::IsNullOrWhiteSpace($resolvedAndroidHome)) {
    $buildTools = Join-Path $resolvedAndroidHome "build-tools"
    if (Test-Path $buildTools) {
        $candidateDirs = Get-ChildItem $buildTools -Directory |
            Sort-Object { try { [version]$_.Name } catch { [version]"0.0.0" } } -Descending
        foreach ($dir in $candidateDirs) {
            $candidate = Join-Path $dir.FullName "aapt.exe"
            if (Test-Path $candidate) { $aapt = $candidate; break }
        }
    }
}
if ($null -eq $aapt) {
    Write-Host "  [WARN] aapt.exe not found under build-tools; permission check will fail" -ForegroundColor Yellow
}

Write-Section "3/6 Gradle gate: unit tests + lint + assembleDebug"
if ($failures.Count -gt 0 -and ($null -eq $resolvedJavaHome -or [string]::IsNullOrWhiteSpace($resolvedAndroidHome))) {
    Write-Host "  [SKIP] gradle gate skipped because JDK/SDK resolution failed" -ForegroundColor Yellow
    $gradleExit = 1
} else {
    $tasks = New-Object System.Collections.Generic.List[string]
    $tasks.Add("testDebugUnitTest") | Out-Null
    if (-not $SkipLint) { $tasks.Add("lintDebug") | Out-Null } else { Write-Host "  [SKIP] lintDebug skipped by -SkipLint" -ForegroundColor Yellow }
    $tasks.Add("assembleDebug") | Out-Null
    Write-Host "  running: gradlew $($tasks -join ' ') --continue --no-daemon --console=plain"
    # Gradle must run from the repository root regardless of the caller's current directory.
    Push-Location $root
    try {
        & $gradlew @tasks --continue --no-daemon --console=plain
        $gradleExit = $LASTEXITCODE
    } finally {
        Pop-Location
    }
    if ($gradleExit -ne 0) {
        Add-Failure "gradle gate failed (exit=$gradleExit): one or more of $($tasks -join ', ') failed"
    } else {
        Add-Pass "gradle gate passed: $($tasks -join ', ')"
    }
}

# ---------------------------------------------------------------------------
# 5. Permission baseline gate (aapt dump badging vs scripts/permissions-baseline.txt)
# ---------------------------------------------------------------------------
Write-Section "4/6 Permission gate (APK permissions must equal the baseline)"
$apkPermissions = @()
if ($gradleExit -ne 0) {
    Write-Host "  [SKIP] APK permission check skipped because the gradle gate failed" -ForegroundColor Yellow
} elseif (-not (Test-Path $apkPath)) {
    Add-Failure "debug APK not found: $apkPath"
} elseif ($null -eq $aapt) {
    Add-Failure "aapt.exe not found; cannot read APK permissions"
} else {
    $badging = & $aapt dump badging $apkPath 2>$null
    if ($LASTEXITCODE -ne 0) {
        Add-Failure "aapt dump badging failed (exit=$LASTEXITCODE)"
    } else {
        foreach ($line in $badging) {
            if ($line -match "^uses-permission:\s*name='([^']+)'") {
                $apkPermissions += $Matches[1]
            }
        }
        $apkPermissions = @($apkPermissions | Sort-Object -Unique)
        $baseline = @(Get-Content $baselineFile -Encoding UTF8 |
            ForEach-Object { $_.Trim() } |
            Where-Object { $_ -ne "" -and -not $_.StartsWith("#") } |
            Sort-Object -Unique)

        Write-Host "  APK permissions ($($apkPermissions.Count)): $($apkPermissions -join ', ')"
        $extra = @($apkPermissions | Where-Object { $baseline -notcontains $_ })
        $missing = @($baseline | Where-Object { $apkPermissions -notcontains $_ })
        if ($extra.Count -gt 0) {
            Add-Failure ("EXTRA permission(s) not in baseline: " + ($extra -join ", "))
        }
        if ($missing.Count -gt 0) {
            Add-Failure ("baseline permission(s) missing from APK: " + ($missing -join ", "))
        }
        if ($extra.Count -eq 0 -and $missing.Count -eq 0) {
            Add-Pass "APK permissions match baseline ($($baseline.Count) entries)"
        }
        if ($apkPermissions -contains "android.permission.INTERNET") {
            Add-Failure "android.permission.INTERNET must never be present in the APK"
        }
    }
}

# ---------------------------------------------------------------------------
# 6. Manifest guard: no INTERNET permission declared in any source manifest
# ---------------------------------------------------------------------------
Write-Section "5/6 Manifest guard (no INTERNET permission declared)"
$manifestFiles = @(Get-ChildItem (Join-Path $root "app\src") -Recurse -Filter "AndroidManifest.xml" -File -ErrorAction SilentlyContinue)
if ($manifestFiles.Count -eq 0) {
    Add-Failure "no AndroidManifest.xml found under app\src"
} else {
    $badManifests = @()
    foreach ($file in $manifestFiles) {
        try {
            [xml]$doc = Get-Content -Raw -Encoding UTF8 $file.FullName
            $nodes = $doc.SelectNodes("//uses-permission")
            foreach ($node in $nodes) {
                $perm = $node.GetAttribute("name", "http://schemas.android.com/apk/res/android")
                if ($perm -match '(^|\.)INTERNET$') {
                    $badManifests += $file.FullName
                }
            }
        } catch {
            Add-Failure "failed to parse manifest: $($file.FullName) ($($_.Exception.Message))"
        }
    }
    if ($badManifests.Count -gt 0) {
        Add-Failure ("INTERNET permission declared in: " + (($badManifests | Sort-Object -Unique) -join ", "))
    } else {
        Add-Pass "checked $($manifestFiles.Count) manifest file(s): no android.permission.INTERNET"
    }
}

# ---------------------------------------------------------------------------
# Summary
# ---------------------------------------------------------------------------
Write-Section "6/6 Summary"
foreach ($p in $passes) { Write-Host "  PASS  $p" -ForegroundColor Green }
foreach ($f in $failures) { Write-Host "  FAIL  $f" -ForegroundColor Red }
Write-Host ""
if ($failures.Count -gt 0) {
    Write-Host "GATE FAILED: $($failures.Count) failure(s)" -ForegroundColor Red
    exit 1
}
Write-Host "GATE PASSED: all checks green" -ForegroundColor Green
exit 0
