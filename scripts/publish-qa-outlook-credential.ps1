param(
    [Parameter(Mandatory)]
    [string] $Repository,

    [ValidatePattern('^[A-Za-z0-9_-]+$')]
    [string] $CredentialId = 'forafOutlookOid1',

    [string] $Environment = 'QA',

    [switch] $SkipVersionBump
)

$ErrorActionPreference = 'Stop'
Get-Command gh -ErrorAction Stop | Out-Null

$exportScript = @'
const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const directory = fs.mkdtempSync('/dev/shm/foraf-outlook-');
try {
  const output = path.join(directory, 'credential.json');
  const result = spawnSync('n8n', [
    'export:credentials', '--id=' + process.env.FORAF_OUTLOOK_EXPORT_ID,
    '--decrypted', '--output=' + output,
  ], { stdio: 'ignore' });
  if (result.status !== 0) throw new Error();
  const [credential] = JSON.parse(fs.readFileSync(output, 'utf8'));
  if (credential.id !== process.env.FORAF_OUTLOOK_EXPORT_ID ||
      credential.type !== 'microsoftOutlookOAuth2Api' ||
      !credential.data?.oauthTokenData?.refresh_token) throw new Error();
  process.stdout.write(JSON.stringify({
    id: credential.id, name: credential.name, type: credential.type, data: credential.data,
  }));
} catch {
  console.error('Could not export a connected Outlook credential with a refresh token.');
  process.exitCode = 1;
} finally {
  fs.rmSync(directory, { recursive: true, force: true });
}
'@

$composeFile = Join-Path (Split-Path -Parent $PSScriptRoot) 'compose.yml'
$credential = $exportScript | docker compose -f $composeFile exec -T -e "FORAF_OUTLOOK_EXPORT_ID=$CredentialId" n8n node
$exportExitCode = $LASTEXITCODE
$credential = ($credential -join "`n").Trim()
if ($exportExitCode -ne 0 -or -not $credential) {
    throw 'The local Outlook credential could not be exported.'
}

try {
    $credential | gh secret set N8N_OUTLOOK_BOOTSTRAP_CREDENTIAL --env $Environment --repo $Repository
    if ($LASTEXITCODE -ne 0) { throw "GitHub did not save the $Environment secret." }
} finally {
    Remove-Variable credential
}

if (-not $SkipVersionBump) {
    $previousErrorAction = $ErrorActionPreference
    $ErrorActionPreference = 'SilentlyContinue'
    $previous = & gh variable get N8N_CREDENTIALS_VERSION --env $Environment --repo $Repository 2>$null
    $previousExitCode = $LASTEXITCODE
    $ErrorActionPreference = $previousErrorAction
    $current = if ($previousExitCode -eq 0 -and $previous) { "$previous".Trim() } else { $null }
    $next = if ($current -match '^\d+$') { [int] $current + 1 } else { 4 }
    & gh variable set N8N_CREDENTIALS_VERSION --env $Environment --repo $Repository --body "$next"
    if ($LASTEXITCODE -ne 0) { throw 'GitHub did not update N8N_CREDENTIALS_VERSION.' }
    Write-Output "Bumped N8N_CREDENTIALS_VERSION to $next so Terraform writes the new secret."
}

Write-Output "$Environment secret saved. Set N8N_WELCOME_EMAIL_PROVIDER=outlook and N8N_OUTLOOK_CREDENTIAL_ID=$CredentialId in the $Environment environment, then deploy."
