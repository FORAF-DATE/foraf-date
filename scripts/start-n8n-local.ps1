$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $repoRoot '.env'

if (Test-Path -LiteralPath $envFile) {
    foreach ($rawLine in Get-Content -LiteralPath $envFile) {
        $line = $rawLine.Trim()
        if (-not $line -or $line.StartsWith('#')) {
            continue
        }
        $parts = $line -split '=', 2
        if ($parts.Count -ne 2) {
            continue
        }
        $name = $parts[0].Trim()
        $value = $parts[1].Trim()
        if (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'"))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        if ($name -eq 'PATIENTS_WEBHOOK_TOKEN') {
            [Environment]::SetEnvironmentVariable($name, $value, 'Process')
        }
    }
}

$env:N8N_SECURE_COOKIE = 'false'

Write-Host 'Starting local n8n on http://localhost:5678 (N8N_SECURE_COOKIE=false)...'
& npx -y n8n
