[CmdletBinding()]
param(
    [string]$ApiBaseUrl = "/api/auth",
    [string]$AndroidApkPath,
    [string]$DesktopInstallerPath
)

$ErrorActionPreference = "Stop"

foreach ($commandName in @("aws", "terraform", "npm")) {
    if (-not (Get-Command $commandName -ErrorAction SilentlyContinue)) {
        throw "Required command '$commandName' was not found. Install it and retry."
    }
}

$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$terraformDirectory = Join-Path $repositoryRoot "terraform\environments\frontend"
$webDirectory = Join-Path $repositoryRoot "clients\web"
$distDirectory = Join-Path $webDirectory "dist"

$terraformOutput = & terraform "-chdir=$terraformDirectory" output -json
if ($LASTEXITCODE -ne 0) {
    throw "Frontend Terraform outputs are unavailable. Initialize and apply terraform\environments\frontend first."
}

$outputs = $terraformOutput | ConvertFrom-Json
$bucketName = [string]$outputs.site_bucket_name.value
$distributionId = [string]$outputs.cloudfront_distribution_id.value
$siteUrl = ([string]$outputs.site_url.value).TrimEnd("/")
$region = [string]$outputs.aws_region.value

if ([string]::IsNullOrWhiteSpace($bucketName) -or
    [string]::IsNullOrWhiteSpace($distributionId) -or
    [string]::IsNullOrWhiteSpace($siteUrl)) {
    throw "Frontend Terraform outputs are incomplete."
}

$androidPath = $null
if (-not [string]::IsNullOrWhiteSpace($AndroidApkPath)) {
    $androidPath = (Resolve-Path -LiteralPath $AndroidApkPath).Path
    if ([System.IO.Path]::GetExtension($androidPath) -ne ".apk") {
        throw "AndroidApkPath must point to an .apk file."
    }
}

$desktopPath = $null
if (-not [string]::IsNullOrWhiteSpace($DesktopInstallerPath)) {
    $desktopPath = (Resolve-Path -LiteralPath $DesktopInstallerPath).Path
    if ([System.IO.Path]::GetExtension($desktopPath) -ne ".exe") {
        throw "DesktopInstallerPath must point to a .exe installer."
    }
}

$hadApiBaseUrl = Test-Path Env:VITE_API_BASE_URL
$previousApiBaseUrl = $env:VITE_API_BASE_URL
try {
    $env:VITE_API_BASE_URL = $ApiBaseUrl
    & npm --prefix $webDirectory run build
    if ($LASTEXITCODE -ne 0) {
        throw "The local web build failed."
    }
}
finally {
    if ($hadApiBaseUrl) {
        $env:VITE_API_BASE_URL = $previousApiBaseUrl
    }
    else {
        Remove-Item Env:VITE_API_BASE_URL -ErrorAction SilentlyContinue
    }
}

if (-not (Test-Path -LiteralPath $distDirectory)) {
    throw "Web build output was not found at '$distDirectory'."
}

& aws s3 sync $distDirectory "s3://$bucketName/" `
    --delete `
    --exclude "downloads/*" `
    --region $region `
    --no-cli-pager
if ($LASTEXITCODE -ne 0) {
    throw "Could not upload the web build to S3."
}

$downloadUrls = @()
if ($androidPath) {
    $key = "downloads/android/app.apk"
    & aws s3 cp $androidPath "s3://$bucketName/$key" `
        --content-type "application/vnd.android.package-archive" `
        --cache-control "public, max-age=300" `
        --region $region `
        --no-cli-pager
    if ($LASTEXITCODE -ne 0) {
        throw "Could not upload the Android APK to S3."
    }
    $downloadUrls += "$siteUrl/$key"
}

if ($desktopPath) {
    $key = "downloads/desktop/installer.exe"
    & aws s3 cp $desktopPath "s3://$bucketName/$key" `
        --content-type "application/octet-stream" `
        --cache-control "public, max-age=300" `
        --region $region `
        --no-cli-pager
    if ($LASTEXITCODE -ne 0) {
        throw "Could not upload the desktop installer to S3."
    }
    $downloadUrls += "$siteUrl/$key"
}

& aws cloudfront create-invalidation `
    --distribution-id $distributionId `
    --paths "/*" `
    --query "Invalidation.Id" `
    --output text `
    --no-cli-pager
if ($LASTEXITCODE -ne 0) {
    throw "Files were uploaded, but CloudFront cache invalidation failed."
}

Write-Output "Web site: $siteUrl"
foreach ($downloadUrl in $downloadUrls) {
    Write-Output "Download: $downloadUrl"
}

if ($ApiBaseUrl -eq "/api/auth") {
    Write-Warning "The frontend environment has no API backend configured. Authentication and patient API calls will not work until an API origin is deployed."
}
