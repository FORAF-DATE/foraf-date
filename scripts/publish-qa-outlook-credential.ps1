param(
    [Parameter(Mandatory)]
    [string] $Repository,

    [string] $Environment = 'QA'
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
    'export:credentials', '--all',
    '--decrypted', '--output=' + output,
  ], { stdio: 'ignore' });
  if (result.status !== 0) throw new Error();
  const connected = JSON.parse(fs.readFileSync(output, 'utf8')).filter((candidate) =>
    candidate.type === 'microsoftOutlookOAuth2Api' && candidate.data?.oauthTokenData?.refresh_token);
  if (connected.length !== 1) throw new Error();
  const [credential] = connected;
  process.stdout.write(JSON.stringify({
    id: credential.id, name: credential.name, type: credential.type, data: credential.data,
  }));
} catch {
  console.error('n8n must hold exactly one connected Outlook credential with a refresh token.');
  process.exitCode = 1;
} finally {
  fs.rmSync(directory, { recursive: true, force: true });
}
'@

$composeFile = Join-Path (Split-Path -Parent $PSScriptRoot) 'compose.yml'
$credential = $exportScript | docker compose -f $composeFile exec -T n8n node
$exportExitCode = $LASTEXITCODE
$credential = ($credential -join "`n").Trim()
if ($exportExitCode -ne 0 -or -not $credential) {
    throw 'The local Outlook credential could not be exported.'
}

try {
    $credential | gh secret set N8N_OUTLOOK_HOTMAIL_BOOTSTRAP_CREDENTIAL --env $Environment --repo $Repository
    if ($LASTEXITCODE -ne 0) { throw "GitHub did not save the $Environment secret." }
} finally {
    Remove-Variable credential
}

Write-Output "$Environment secret saved. Deploy to apply it."
