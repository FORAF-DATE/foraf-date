[CmdletBinding()]
param(
    [switch]$AutoApprove,
    [switch]$SkipInit
)

$ErrorActionPreference = "Stop"

foreach ($commandName in @("aws", "terraform", "npm")) {
    if (-not (Get-Command $commandName -ErrorAction SilentlyContinue)) {
        throw "Required command '$commandName' was not found. Install it and retry."
    }
}

$qaDirectory = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$repositoryRoot = (Resolve-Path (Join-Path $qaDirectory "..\..\..")).Path
$apkPath = Join-Path $repositoryRoot "clients\android\app\build\outputs\apk\debug\app-debug.apk"
$desktopPath = Join-Path $repositoryRoot "clients\desktop\release\FORAF-DATE-Desktop-Setup-1.0.0-x64.exe"

$missing = @()
if (-not (Test-Path -LiteralPath $apkPath)) { $missing += $apkPath }
if (-not (Test-Path -LiteralPath $desktopPath)) { $missing += $desktopPath }

if ($missing.Count -gt 0) {
    $details = $missing -join [Environment]::NewLine
    throw @"
Required artifacts are missing:
$details

Build them first (from the repository root):
  `$env:CAPACITOR_SERVER_URL = "<QA_API_URL>"
  Push-Location .\clients\android
  npm run cap:sync
  .\gradlew.bat assembleDebug
  Pop-Location
  `$env:VITE_API_BASE_URL = "<QA_API_URL>/api/auth"
  `$env:VITE_CATALOG_API_BASE_URL = "<QA_API_URL>/api/v1"
  `$env:VITE_MEDP_API_BASE_URL = "<QA_API_URL>/api/v1/medical-professionals"
  `$env:VITE_APPOINTMENTS_API_BASE_URL = "<QA_API_URL>/api/v1/appointments"
  `$env:VITE_RECORDS_API_BASE_URL = "<QA_API_URL>/api/v1/records"
  `$env:VITE_ORDERS_API_BASE_URL = "<QA_API_URL>/api/v1"
  npm run build:installer --workspace foraf-date-desktop
"@
}

if (-not $SkipInit) {
    & terraform "-chdir=$qaDirectory" init
    if ($LASTEXITCODE -ne 0) { throw "terraform init failed." }
}

$applyArguments = @("-chdir=$qaDirectory", "apply")
if ($AutoApprove) { $applyArguments += "-auto-approve" }

& terraform @applyArguments
if ($LASTEXITCODE -ne 0) { throw "terraform apply failed." }

$outputJson = & terraform "-chdir=$qaDirectory" output -json
if ($LASTEXITCODE -ne 0) { throw "Could not read Terraform outputs." }
$outputs = $outputJson | ConvertFrom-Json

if (-not $outputs.frontend_publish_active.value) {
    Write-Warning "The backend is not deployed (backend_image_tags is null), so the SPA, APK, and installer were NOT uploaded. Build and push images, update backend_image_tags, and run this script again."
}

Write-Output "Web site: $($outputs.frontend_site_url.value)"
Write-Output "Android:  $($outputs.frontend_android_download_url.value)"
Write-Output "Desktop:  $($outputs.frontend_desktop_download_url.value)"
