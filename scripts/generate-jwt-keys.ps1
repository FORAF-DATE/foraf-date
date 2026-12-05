[CmdletBinding()]
param(
    [switch]$UpdateEnv,
    [switch]$Json,
    [string]$EnvFile
)

$ErrorActionPreference = 'Stop'

function Find-OpenSsl {
    $command = Get-Command openssl -ErrorAction SilentlyContinue
    if ($command) {
        return $command.Source
    }

    $candidates = @()
    if ($env:ProgramFiles) {
        $candidates += Join-Path $env:ProgramFiles 'Git\usr\bin\openssl.exe'
    }
    $programFilesX86 = [Environment]::GetEnvironmentVariable('ProgramFiles(x86)')
    if ($programFilesX86) {
        $candidates += Join-Path $programFilesX86 'Git\usr\bin\openssl.exe'
    }

    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path -LiteralPath $candidate)) {
            return $candidate
        }
    }

    return $null
}

function Set-EnvValue {
    param(
        [string]$Content,
        [string]$Name,
        [string]$Value
    )

    $pattern = '(?m)^' + [regex]::Escape($Name) + '=[^\r\n]*'
    if ([regex]::IsMatch($Content, $pattern)) {
        return [regex]::Replace($Content, $pattern, "$Name=$Value")
    }

    $separator = if ($Content.Length -gt 0 -and -not $Content.EndsWith("`n")) { "`n" } else { '' }
    return $Content + $separator + "$Name=$Value`n"
}

$openssl = Find-OpenSsl
if (-not $openssl) {
    throw 'OpenSSL was not found. Install Git for Windows or OpenSSL and try again.'
}

$tempDir = Join-Path ([IO.Path]::GetTempPath()) ('foraf-jwt-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tempDir | Out-Null

try {
    $privatePemPath = Join-Path $tempDir 'auth-private.pem'
    $publicPemPath = Join-Path $tempDir 'auth-public.pem'

    & $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out $privatePemPath 2>$null
    if ($LASTEXITCODE -ne 0) {
        throw 'OpenSSL failed to generate the RSA private key.'
    }

    & $openssl pkey -pubout -in $privatePemPath -out $publicPemPath 2>$null
    if ($LASTEXITCODE -ne 0) {
        throw 'OpenSSL failed to derive the RSA public key.'
    }

    $privatePem = [IO.File]::ReadAllText($privatePemPath)
    $publicPem = [IO.File]::ReadAllText($publicPemPath)
    if ($privatePem -notmatch '-----BEGIN PRIVATE KEY-----') {
        throw 'OpenSSL did not produce a PKCS#8 private key.'
    }
    if ($publicPem -notmatch '-----BEGIN PUBLIC KEY-----') {
        throw 'OpenSSL did not produce an X.509 public key.'
    }

    $privateKeyB64 = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes($privatePem))
    $publicKeyB64 = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes($publicPem))

    if ($UpdateEnv) {
        $targetEnvFile = if ($EnvFile) { $EnvFile } else { Join-Path (Split-Path -Parent $PSScriptRoot) '.env' }
        if (-not (Test-Path -LiteralPath $targetEnvFile -PathType Leaf)) {
            throw "Environment file not found: $targetEnvFile. Copy .env.example to .env first."
        }
        $targetEnvFile = (Resolve-Path -LiteralPath $targetEnvFile).ProviderPath

        $content = [IO.File]::ReadAllText($targetEnvFile)
        $content = Set-EnvValue $content 'AUTH_JWT_PRIVATE_KEY_B64' $privateKeyB64
        $content = Set-EnvValue $content 'AUTH_JWT_PUBLIC_KEY_B64' $publicKeyB64
        $content = Set-EnvValue $content 'PATIENTS_JWT_PUBLIC_KEY_B64' $publicKeyB64

        $tempEnvFile = "$targetEnvFile.$([guid]::NewGuid().ToString('N')).tmp"
        try {
            [IO.File]::WriteAllText($tempEnvFile, $content, (New-Object System.Text.UTF8Encoding($false)))
            Move-Item -LiteralPath $tempEnvFile -Destination $targetEnvFile -Force
        } finally {
            Remove-Item -LiteralPath $tempEnvFile -Force -ErrorAction SilentlyContinue
        }
        if (-not $Json) {
            Write-Host "Updated $targetEnvFile"
        }
    }

    if ($Json) {
        [ordered]@{
            auth_jwt_private_key_b64     = $privateKeyB64
            auth_jwt_public_key_b64      = $publicKeyB64
            patients_jwt_public_key_b64  = $publicKeyB64
        } | ConvertTo-Json -Compress
    } elseif (-not $UpdateEnv) {
        Write-Output "AUTH_JWT_PRIVATE_KEY_B64=$privateKeyB64"
        Write-Output "AUTH_JWT_PUBLIC_KEY_B64=$publicKeyB64"
        Write-Output "PATIENTS_JWT_PUBLIC_KEY_B64=$publicKeyB64"
    }
} finally {
    Remove-Item -LiteralPath $privatePemPath, $publicPemPath -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $tempDir -ErrorAction SilentlyContinue
}
