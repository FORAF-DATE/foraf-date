<#
.SYNOPSIS
  Opens the SSH tunnels (or a shell) to the private QA services through the bastion.
.DESCRIPTION
  Every address is read from AWS each time, so nothing has to be copied by hand. It changes nothing in AWS.
  Needs current AWS credentials and the bastion key (see terraform/environments/qa/README.md, "Bastion host").
.EXAMPLE
  .\scripts\qa-tunnel.ps1 all
.EXAMPLE
  .\scripts\qa-tunnel.ps1 postgres,directory
.EXAMPLE
  .\scripts\qa-tunnel.ps1 shell-kafka
#>
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [ValidateSet('all', 'postgres', 'redis', 'n8n', 'rabbitmq', 'balancer', 'directory',
        'shell-bastion', 'shell-n8n', 'shell-rabbitmq', 'shell-kafka')]
    [string[]] $Target,
    [string] $Key = "$HOME\.ssh\foraf_bastion",
    [string] $Name = 'foraf-date-qa'
)

$ErrorActionPreference = 'Stop'

function Invoke-Aws {
    $output = & aws @args
    if ($LASTEXITCODE -ne 0) { throw 'AWS refused the query. Is the lab on and are the credentials current?' }
    return $output
}

function Get-Instance([string] $Suffix) {
    $found = Invoke-Aws ec2 describe-instances --filters "Name=tag:Name,Values=$Name-$Suffix" `
        'Name=instance-state-name,Values=running' --output json | ConvertFrom-Json
    $instance = $found.Reservations | ForEach-Object { $_.Instances } | Select-Object -First 1
    if (-not $instance) { throw "There is no running instance $Name-$Suffix." }
    return $instance
}

function New-Forward([int] $Port, [string] $Address, [int] $RemotePort, [string] $Label) {
    if (-not $Address -or $Address -eq 'None') { throw "$Label was not found in AWS." }
    [pscustomobject]@{ Port = $Port; Address = $Address; RemotePort = $RemotePort; Label = $Label }
}

if (-not (Test-Path $Key)) { throw "The private key $Key does not exist." }

$bastion = Get-Instance 'bastion-ec2'
$bastionIp = $bastion.PublicIpAddress
$destination = "ec2-user@$bastionIp"

# A blocked address only shows as a timeout, so say it before connecting.
$mine = (Invoke-RestMethod https://checkip.amazonaws.com).Trim()
$allowed = (Invoke-Aws ec2 describe-security-groups --group-ids $bastion.SecurityGroups[0].GroupId `
        --query 'SecurityGroups[0].IpPermissions[].IpRanges[].CidrIp' --output text) -split '\s+'
if ($allowed -notcontains "$mine/32") {
    Write-Warning "Your address is $mine and the bastion allows $($allowed -join ', '). If it does not connect, update BASTION_ALLOWED_CIDRS and deploy again."
}

$shells = @($Target | Where-Object { $_ -like 'shell-*' })
if ($shells.Count -gt 0) {
    if ($Target.Count -gt 1) { throw 'A shell is opened on its own, one at a time.' }
    $machine = $shells[0].Substring(6)
    if ($machine -eq 'bastion') {
        & ssh -i $Key $destination
        return
    }
    $suffix = @{ n8n = 'n8n-ec2'; rabbitmq = 'rabbitmq'; kafka = 'kafka' }[$machine]
    $instance = Get-Instance $suffix
    # The key is lent to the machine for 60 seconds.
    Invoke-Aws ec2-instance-connect send-ssh-public-key --instance-id $instance.InstanceId --instance-os-user ec2-user `
        --ssh-public-key "file://$Key.pub" | Out-Null
    # ssh may run the proxy command through a Unix shell, which drops backslashes.
    $proxyKey = $Key -replace '\\', '/'
    & ssh -i $Key -o "ProxyCommand=ssh -i `"$proxyKey`" -W %h:%p $destination" "ec2-user@$($instance.PrivateIpAddress)"
    if ($LASTEXITCODE -eq 255) {
        Write-Warning "If SSH says the host key changed because the lab recreated the machine, forget the old one with: ssh-keygen -R $($instance.PrivateIpAddress)"
    }
    return
}

if ($Target -contains 'all') { $Target = 'n8n', 'rabbitmq', 'balancer', 'redis', 'postgres', 'directory' }

$forwards = @(foreach ($item in $Target) {
        switch ($item) {
            'n8n' { New-Forward 25678 (Get-Instance 'n8n-ec2').PrivateIpAddress 5678 'n8n      http://localhost:25678' }
            'rabbitmq' { New-Forward 25672 (Get-Instance 'rabbitmq').PrivateIpAddress 15672 'RabbitMQ http://localhost:25672' }
            'balancer' {
                $dns = Invoke-Aws elbv2 describe-load-balancers --query "LoadBalancers[?Scheme=='internal' && LoadBalancerName=='$Name-alb'].DNSName | [0]" --output text
                New-Forward 28088 $dns 80 'Internal load balancer http://localhost:28088'
            }
            'redis' {
                $redis = Invoke-Aws elasticache describe-cache-clusters --show-cache-node-info `
                    --query "CacheClusters[?starts_with(CacheClusterId, '$Name')].CacheNodes[0].Endpoint.Address | [0]" --output text
                New-Forward 26379 $redis 6379 'Redis    localhost:26379'
            }
            'postgres' {
                $port = 25432
                foreach ($service in 'appointments', 'auth', 'patients', 'medical-professionals', 'service-catalog', 'medical-records',
                    'clinical-orders') {
                    $address = Invoke-Aws rds describe-db-instances --db-instance-identifier "$Name-ms-$service" `
                        --query 'DBInstances[0].Endpoint.Address' --output text
                    New-Forward $port $address 5432 "Database localhost:$port (ms-$service)"
                    $port++
                }
            }
            'directory' {
                $address = Invoke-Aws ds describe-directories `
                    --query "DirectoryDescriptions[?Name=='foraf.local'].DnsIpAddrs[0] | [0]" --output text
                New-Forward 10389 $address 389 'Active Directory localhost:10389'
            }
        }
    })

$options = @('-i', $Key, '-N', '-o', 'ExitOnForwardFailure=yes', '-o', 'ServerAliveInterval=60')
foreach ($forward in $forwards) {
    $options += '-L', "$($forward.Port):$($forward.Address):$($forward.RemotePort)"
}

Write-Host "`nOpening through the bastion ($bastionIp):"
$forwards | ForEach-Object { Write-Host "  $($_.Label)" }
Write-Host "`nLeave this window open. Ctrl+C closes the tunnels.`n"
& ssh @options $destination
if ($LASTEXITCODE -ne 0) { Write-Warning 'The tunnel closed with an error; the message above says why.' }
