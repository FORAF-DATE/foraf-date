$ErrorActionPreference = 'Stop'

# Repeatable: creates only what is missing, then joins the domain. SSM fills in the document parameters.
$domainName = '{{ DomainName }}'
$dnsAddresses = '{{ DnsAddresses }}'.Split(',')
$adminSecretId = '{{ AdminSecretId }}'
$staffSecretId = '{{ StaffSecretId }}'
$readerSecretId = '{{ ReaderSecretId }}'
$staffAccounts = '{{ StaffAccounts }}' | ConvertFrom-Json
$region = '{{ Region }}'

$netbios = $domainName.Split('.')[0].ToUpper()
$baseDn = 'DC=' + ($domainName.Split('.') -join ',DC=')
$server = $dnsAddresses[0]

function Get-SecretJson($secretId) {
    (Get-SECSecretValue -SecretId $secretId -Region $region).SecretString | ConvertFrom-Json
}

# Make the controllers the resolver and install the Active Directory module.
$adapter = Get-NetAdapter | Where-Object Status -eq 'Up' | Select-Object -First 1
Set-DnsClientServerAddress -InterfaceIndex $adapter.ifIndex -ServerAddresses $dnsAddresses
if (-not (Get-WindowsFeature RSAT-AD-PowerShell).Installed) {
    Install-WindowsFeature RSAT-AD-PowerShell | Out-Null
}
Import-Module ActiveDirectory

$admin = Get-SecretJson $adminSecretId
$credential = New-Object System.Management.Automation.PSCredential(
    "$netbios\$($admin.username)", (ConvertTo-SecureString $admin.password -AsPlainText -Force))
$ad = @{ Server = $server; Credential = $credential }

# The controllers can take a few minutes to answer after the directory becomes active.
for ($attempt = 1; $attempt -le 20; $attempt++) {
    try { Get-ADDomain @ad | Out-Null; break } catch {
        if ($attempt -eq 20) { throw }
        Start-Sleep -Seconds 30
    }
}

function Ensure-OU($name, $path) {
    if (-not (Get-ADOrganizationalUnit -Filter "Name -eq '$name'" -SearchBase $path -SearchScope OneLevel @ad)) {
        New-ADOrganizationalUnit -Name $name -Path $path -ProtectedFromAccidentalDeletion $true @ad
    }
    "OU=$name,$path"
}

$rootOu = Ensure-OU 'FORAF' $baseDn
$usersOu = Ensure-OU 'Users' $rootOu
$groupsOu = Ensure-OU 'Groups' $rootOu

# The group names carry a prefix because the built-in Administrators group already exists.
$groups = @{
    Administrators = 'FORAF-Administrators'
    Receptionists  = 'FORAF-Receptionists'
    Specialists    = 'FORAF-Specialists'
}
foreach ($label in $groups.Keys) {
    $groupName = $groups[$label]
    if (-not (Get-ADGroup -Filter "SamAccountName -eq '$groupName'" @ad)) {
        New-ADGroup -Name $groupName -SamAccountName $groupName -GroupScope Global `
            -GroupCategory Security -Path $groupsOu -Description "FORAF-DATE staff: $label" @ad
    }
}

# The administrators group may enable and disable the staff accounts, and nothing else about them: ms-auth binds
# as the administrator who asks for it, so this permission is what decides who can change an account.
# The right is only the account flags (userAccountControl) on the user objects below the Users OU.
$drive = 'DIRSEED'
if (-not (Get-PSDrive -Name $drive -ErrorAction SilentlyContinue)) {
    New-PSDrive -Name $drive -PSProvider ActiveDirectory -Root '' -Server $server -Credential $credential | Out-Null
}
$administratorsGroup = Get-ADGroup -Identity $groups.Administrators @ad
# The schema holds the identifiers of the attribute and of the user class that the right refers to.
$schemaDn = (Get-ADRootDSE @ad).schemaNamingContext
function Get-SchemaGuid($name) {
    [Guid](Get-ADObject -SearchBase $schemaDn -Filter "lDAPDisplayName -eq '$name'" -Properties schemaIDGUID @ad).schemaIDGUID
}
$accountControlGuid = Get-SchemaGuid 'userAccountControl'
$userClassGuid = Get-SchemaGuid 'user'
$usersAclPath = "${drive}:\$usersOu"
$usersAcl = Get-Acl -Path $usersAclPath
$delegated = $usersAcl.Access | Where-Object {
    $_.IdentityReference.Value -eq "$netbios\$($groups.Administrators)" -and $_.ObjectType -eq $accountControlGuid -and
    $_.AccessControlType -eq 'Allow' -and ($_.ActiveDirectoryRights -band [System.DirectoryServices.ActiveDirectoryRights]::WriteProperty)
}
if (-not $delegated) {
    $rule = New-Object System.DirectoryServices.ActiveDirectoryAccessRule(
        $administratorsGroup.SID, [System.DirectoryServices.ActiveDirectoryRights]::WriteProperty,
        [System.Security.AccessControl.AccessControlType]::Allow, $accountControlGuid,
        [System.DirectoryServices.ActiveDirectorySecurityInheritance]::Descendents, $userClassGuid)
    $usersAcl.AddAccessRule($rule)
    Set-Acl -Path $usersAclPath -AclObject $usersAcl
}

# Only the members of this delegated group can manage password policies, and Admin is not one by default.
$policyAdminsGroup = Get-ADGroup -Identity 'AWS Delegated Fine Grained Password Policy Administrators' @ad
$adminUser = Get-ADUser -Identity $admin.username -Properties MemberOf @ad
if ($adminUser.MemberOf -notcontains $policyAdminsGroup.DistinguishedName) {
    Add-ADGroupMember -Identity $policyAdminsGroup -Members $adminUser @ad
}

# Password complexity and account lockout for every staff account.
# AWS Managed Microsoft AD does not let new policies be created: it ships five (CustomerPSO-01 to 05) whose
# settings can be edited but whose precedence cannot. The first one is edited and applied to the staff groups.
$policyName = 'CustomerPSO-01'
# A membership added a moment ago can take a few minutes to apply, so the first attempts may be denied.
for ($attempt = 1; $attempt -le 10; $attempt++) {
    try {
        Set-ADFineGrainedPasswordPolicy -Identity $policyName -ComplexityEnabled $true `
            -MinPasswordLength 14 -PasswordHistoryCount 12 -MaxPasswordAge '90.00:00:00' `
            -MinPasswordAge '0.00:00:00' -ReversibleEncryptionEnabled $false -LockoutThreshold 5 `
            -LockoutObservationWindow '0.00:30:00' -LockoutDuration '0.00:30:00' @ad
        break
    } catch [System.UnauthorizedAccessException] {
        if ($attempt -eq 10) { throw }
        Start-Sleep -Seconds 30
    }
}
Add-ADFineGrainedPasswordPolicySubject -Identity $policyName `
    -Subjects ($groups.Values | ForEach-Object { "CN=$_,$groupsOu" }) @ad

# Staff accounts. The password in the staff secret is the source of truth: an enabled account
# whose directory password no longer matches it is reset and unlocked. A disabled account is left
# untouched so that disabling it keeps working.
Add-Type -AssemblyName System.DirectoryServices.AccountManagement
$context = New-Object System.DirectoryServices.AccountManagement.PrincipalContext('Domain', $server)
$seed = Get-SecretJson $staffSecretId
foreach ($account in $staffAccounts) {
    $username = $seed.($account.usernameKey)
    $password = $seed.($account.passwordKey)
    if (-not $username -or -not $password) { throw "Missing $($account.usernameKey) or $($account.passwordKey) in the staff secret" }
    $groupName = $groups[$account.group]
    $securePassword = ConvertTo-SecureString $password -AsPlainText -Force
    $user = Get-ADUser -Filter "SamAccountName -eq '$username'" @ad
    if (-not $user) {
        New-ADUser -Name $username -SamAccountName $username `
            -UserPrincipalName "$username@$domainName" -Path $usersOu -Enabled $true `
            -AccountPassword $securePassword -PasswordNeverExpires $false @ad
    } elseif ($user.Enabled -and -not $context.ValidateCredentials($username, $password)) {
        Set-ADAccountPassword -Identity $user -Reset -NewPassword $securePassword @ad
        Unlock-ADAccount -Identity $user @ad
    }
    Add-ADGroupMember -Identity $groupName -Members $username @ad
}

# Read-only account of MS-Auth. It belongs to no group, so it cannot sign in as staff or change anything, and its
# password does not expire because the safety net would stop working. The secret is the source of truth.
$reader = Get-SecretJson $readerSecretId
$readerPassword = ConvertTo-SecureString $reader.password -AsPlainText -Force
$readerUser = Get-ADUser -Filter "SamAccountName -eq '$($reader.username)'" @ad
if (-not $readerUser) {
    New-ADUser -Name $reader.username -SamAccountName $reader.username `
        -UserPrincipalName "$($reader.username)@$domainName" -Path $usersOu -Enabled $true `
        -AccountPassword $readerPassword -PasswordNeverExpires $true @ad
} elseif (-not $context.ValidateCredentials($reader.username, $reader.password)) {
    Set-ADAccountPassword -Identity $readerUser -Reset -NewPassword $readerPassword @ad
    Unlock-ADAccount -Identity $readerUser @ad
}

# Join the domain last. The restart ends this run; the next run finds nothing left to change.
if (-not (Get-CimInstance Win32_ComputerSystem).PartOfDomain) {
    Add-Computer -DomainName $domainName -Credential $credential -Force
    shutdown.exe /r /t 30
}
