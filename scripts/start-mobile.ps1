param(
    [string]$AppUrl,
    [string]$ApkUrl,
    [int]$ApkPort = 8000,
    [switch]$NoCompose,
    [switch]$NoOpen
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $repoRoot

function Get-LanIpv4 {
    $adapter = Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
        $_.IPAddress -notlike '127.*' -and
        $_.IPAddress -notlike '169.254.*' -and
        $_.InterfaceAlias -like '*Wi-Fi*'
    } | Select-Object -First 1

    if (-not $adapter) {
        $adapter = Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
            $_.IPAddress -notlike '127.*' -and
            $_.IPAddress -notlike '169.254.*'
        } | Select-Object -First 1
    }

    if (-not $adapter) {
        throw 'No LAN IPv4 address found.'
    }

    return $adapter.IPAddress
}

function Assert-PublicUrl {
    param([string]$Url, [string]$Name)

    $Url = $Url.TrimEnd('/')
    if ($Url -notmatch '^https?://') {
        throw "$Name must start with http:// or https://"
    }
    if ($Url -match '^http://(localhost|127\.0\.0\.1)(:\d+)?') {
        throw "$Name must use the LAN IP or HTTPS so the phone can open it."
    }
    return $Url
}

function Wait-ForUrl {
    param([string]$Url, [string]$Method = 'Get', [int]$Attempts = 30)

    for ($i = 0; $i -lt $Attempts; $i++) {
        try {
            $response = Invoke-WebRequest -Uri $Url -Method $Method -UseBasicParsing -TimeoutSec 3
            if ($response.StatusCode -ge 200 -and $response.StatusCode -lt 400) {
                return
            }
        } catch {
            Start-Sleep -Seconds 1
        }
    }

    throw "URL did not respond: $Url"
}

if (-not [string]::IsNullOrWhiteSpace($ApkUrl)) {
    $ApkUrl = Assert-PublicUrl -Url $ApkUrl -Name 'ApkUrl'
} else {
    $ip = Get-LanIpv4
    $localAppUrl = [string]::IsNullOrWhiteSpace($AppUrl)

    if ($localAppUrl -and -not $NoCompose) {
        docker compose --profile patients up -d --build --wait
        if ($LASTEXITCODE -ne 0) {
            throw 'docker compose failed.'
        }
    }

    if ($localAppUrl) {
        $bindings = @(docker compose port web 80)
        if ($LASTEXITCODE -ne 0 -or $bindings.Count -eq 0 -or $bindings[0] -notmatch ':([0-9]+)$') {
            throw 'Could not determine the published Web port. Start Docker Compose or pass -AppUrl.'
        }
        $AppUrl = "http://$($ip):$($Matches[1])"
    }

    $AppUrl = Assert-PublicUrl -Url $AppUrl -Name 'AppUrl'
    Wait-ForUrl -Url $AppUrl -Method Get

    $androidDir = Join-Path $repoRoot 'clients\android'
    Push-Location -LiteralPath $androidDir
    try {
        $env:CAPACITOR_SERVER_URL = $AppUrl
        npm run cap:sync
        if ($LASTEXITCODE -ne 0) {
            throw 'npm run cap:sync failed.'
        }
    } finally {
        Pop-Location
    }

    if (-not $env:ANDROID_HOME) {
        $defaultSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
        if (Test-Path -LiteralPath $defaultSdk) {
            $env:ANDROID_HOME = $defaultSdk
        }
    }

    if ($env:ANDROID_HOME) {
        $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
    }

    Push-Location -LiteralPath $androidDir
    try {
        & '.\gradlew.bat' assembleDebug
        if ($LASTEXITCODE -ne 0) {
            throw 'gradlew assembleDebug failed.'
        }
    } finally {
        Pop-Location
    }

    $apkDir = Join-Path $androidDir 'app\build\outputs\apk\debug'
    $apk = Join-Path $apkDir 'app-debug.apk'
    if (-not (Test-Path -LiteralPath $apk)) {
        throw "APK not found: $apk"
    }

    $ApkUrl = "http://$($ip):$ApkPort/app-debug.apk"
    $listener = Get-NetTCPConnection -LocalPort $ApkPort -State Listen -ErrorAction SilentlyContinue
    if ($listener) {
        try {
            Wait-ForUrl -Url $ApkUrl -Method Head -Attempts 1
        } catch {
            throw "Port $ApkPort is in use. Select another port with -ApkPort."
        }
    }
    if (-not $listener) {
        $serveArgs = "/c npx --yes serve -l tcp://0.0.0.0:$ApkPort `"$apkDir`""
        Start-Process -FilePath 'cmd.exe' -ArgumentList $serveArgs -WorkingDirectory $repoRoot -WindowStyle Hidden | Out-Null
    }

    Wait-ForUrl -Url $ApkUrl -Method Head
}

$qrDir = Join-Path $repoRoot 'artifacts'
if (-not (Test-Path -LiteralPath $qrDir)) {
    New-Item -ItemType Directory -Path $qrDir | Out-Null
}

$qrPath = Join-Path $qrDir 'app-qr.png'
& npx --yes qrcode -o $qrPath $ApkUrl
if ($LASTEXITCODE -ne 0) {
    throw 'QR generation failed.'
}

if (-not $NoOpen) {
    Start-Process -FilePath $qrPath | Out-Null
}

Write-Output "APK: $ApkUrl"
if ($AppUrl) {
    Write-Output "App loaded by APK: $AppUrl"
}
Write-Output "QR: $qrPath"
Write-Output 'Scan the QR on an Android phone and allow installation from unknown sources.'

if ($localAppUrl -and -not $NoCompose) {
    Write-Output 'Stop the local stack with: docker compose --profile patients down'
}
