# Staff identity and the directory (QA)

How the FORAF-DATE staff (administrators, receptionists and ophthalmologists) sign in with Active Directory,
how the directory is built in AWS, and what to do when something fails. Patients are not part of this: they keep
their accounts in `ms-auth` and will move to Cognito later.

Jira: FOR-137 (`INFRA-DIR-01`) with FOR-226 (directory), FOR-227 (administration instance and seed script) and
FOR-228 (`ms-auth` against the directory).

## What was built

| Piece | What it is | Where |
|---|---|---|
| Directory | AWS Managed Microsoft AD, Standard edition, domain `foraf.local` (NetBIOS `FORAF`), two domain controllers in two private subnets | `terraform/environments/qa/modules/directory/main.tf` |
| Administration instance | Windows Server 2022 (`t3.medium`), no public address, joined to the domain, reachable only through SSM | `.../modules/directory/admin.tf` |
| Seed script | PowerShell run on that instance by an SSM association: creates the OUs, groups, password policy and staff accounts | `.../modules/directory/scripts/seed-directory.ps1` |
| `ms-auth` | Checks the password with an LDAP bind and maps the groups to a role | `services/ms-auth/.../directory/` |
| Test directory | OpenLDAP container that stands in for AD in local development and in the CI | `services/ms-auth/ldap/` |

The whole directory is behind one switch: the GitHub variable `ENABLE_DIRECTORY` of the `QA` environment
(`true` creates it, anything else destroys it).

## Topology

```mermaid
flowchart LR
    subgraph Clients
        D[Electron desktop]
    end
    D -->|HTTPS| G[API Gateway] --> A[ALB]
    subgraph VPC["QA VPC (private subnets, no NAT)"]
        A --> M["ms-auth (ECS Fargate)"]
        M -->|"LDAP 389 TCP/UDP, only from the ms-auth security group"| DC1["Domain controller 1"]
        M -->|"LDAP 389 TCP/UDP"| DC2["Domain controller 2"]
        W["Windows administration instance"] -->|"AD tools, PowerShell"| DC1
        W -.->|"SSM over interface endpoints (443)"| E["ssm, ssmmessages, ec2messages endpoints"]
        M --> DB[(ms-auth PostgreSQL)]
    end
    W -->|"reads secrets"| S["Secrets Manager: directory admin, staff seed"]
```

- The directory has no public address. The only client that can reach port 389 is the security group of `ms-auth`.
- The administration instance can only talk to the VPC. Nobody connects to it by RDP; commands reach it through
  SSM (`aws ssm send-command`).
- The directory is created with a built-in `Admin` account whose password Terraform generates and keeps in the secret
  `foraf-date-qa/directory/admin`. Only the seed script uses it. `ms-auth` never receives it.

## Structure inside the directory

AWS creates the OU `FORAF` (named after the NetBIOS name) with `Users` and `Computers` inside. The seed script
reuses it and adds `Groups`.

| Object | Name |
|---|---|
| Staff accounts | `OU=Users,OU=FORAF,DC=foraf,DC=local` |
| Groups | `OU=Groups,OU=FORAF,DC=foraf,DC=local` |
| Groups | `FORAF-Administrators`, `FORAF-Receptionists`, `FORAF-Specialists` |

The groups carry the `FORAF-` prefix because `Administrators` already exists as a built-in group.

| Group | Role in the token |
|---|---|
| `FORAF-Administrators` | `ADMINISTRATOR` |
| `FORAF-Receptionists` | `RECEPTIONIST` |
| `FORAF-Specialists` | `OPHTHALMOLOGIST` |

If an account is in several groups, the most privileged role wins (administrator, then receptionist, then
ophthalmologist). An account with none of them is rejected.

### Password policy

AWS Managed AD does not allow creating password policies: it ships five (`CustomerPSO-01` to `CustomerPSO-05`) whose
settings can be edited but whose precedence cannot. The script edits `CustomerPSO-01` and assigns it to the three
groups:

- 14 characters minimum, complexity enabled, 12 passwords of history, maximum age 90 days.
- Lockout after 5 wrong attempts, for 30 minutes.

To edit it the `Admin` account has to be a member of `AWS Delegated Fine Grained Password Policy Administrators`;
the script adds it.

## Staff sign-in

```mermaid
sequenceDiagram
    participant U as Electron
    participant M as ms-auth
    participant L as Directory
    participant P as ms-auth database
    U->>M: POST /api/auth/staff/login (username, password)
    M->>L: simple bind as username@foraf.local
    alt wrong password or unknown user
        L-->>M: invalid credentials
        M-->>U: 422 INVALID_CREDENTIALS
    else disabled account
        L-->>M: bind rejected (AD sub-code 533)
        M-->>U: 403 ACCOUNT_DISABLED
    else valid
        M->>L: search (sAMAccountName=username) then (member=userDN)
        L-->>M: groups of the account
        M->>P: find or create the users row by username
        M-->>U: 200, session cookie and RS256 token with the role
    end
```

- `ms-auth` binds as the person who signs in, so it needs no service account and stores no staff password.
- The `users` table keeps one row per staff member, only to give a stable account id (the token subject, used by
  `ms-medical-professionals`). The row is created or linked at the first sign-in, and its `password_hash` is empty.
  An account of a patient cannot be used for staff sign-in.
- The bind uses the controllers in the order of `AUTH_LDAP_URLS` and moves to the next one if the first does not
  answer. The addresses come from Terraform, not from a secret.

Error codes of the staff sign-in:

| Response | Meaning |
|---|---|
| 422 `INVALID_CREDENTIALS` | Wrong password or unknown user |
| 403 `ACCOUNT_DISABLED` | The account is disabled in the directory |
| 403 `ACCOUNT_TYPE_FORBIDDEN` | In no staff group, or the username belongs to a patient |
| 403 `ACCOUNT_INACTIVE` | The row in `ms-auth` is inactive |
| 503 `DIRECTORY_UNAVAILABLE` | `ms-auth` could not complete the request to the directory |

## How the accounts get there

1. The GitHub secrets `AUTH_SEED_*` of the `QA` environment hold the usernames and passwords.
2. The deployment uploads them to the secret `foraf-date-qa/staff-seed` of Secrets Manager.
3. The SSM association `foraf-date-qa-directory-seed` runs the script on the administration instance. It runs when the
   document changes, at the end of every QA deployment, and every 30 minutes as a safety net.
4. The script only creates what is missing, so it is safe to repeat. For an existing enabled account it checks the
   password against the secret and resets it if it changed. A disabled account is left untouched.

A password change in GitHub reaches the directory in minutes: after the deployment publishes the secret, the workflow
starts the association.

## Onboarding guide

Commands run on the administration instance through SSM. They need the `Admin` credentials, which the instance reads
from Secrets Manager.

| Task | How |
|---|---|
| Add a staff account | Today the code knows four fixed accounts. A fifth one needs an entry in `staff_accounts` of the directory module (username key, password key and group), the two new GitHub secrets, and the new keys in `terraform/environments/qa/scripts/configure-qa-staff.sh` and in the secrets passed by `deploy-qa.yml` and `promotion.yml`; the script then creates it. For a one-off account, `New-ADUser` on the administration instance also works, but nothing keeps its password in sync. |
| Change a password | Change the GitHub secret and deploy. |
| Disable an account | The administrator uses the `Personal` screen of the desktop application (or `POST /api/auth/staff/accounts/{username}/disable`). The person gets `403 ACCOUNT_DISABLED` and the open sessions are closed. In the directory: `Disable-ADAccount -Identity <username>`. The seed script never re-enables it. |
| Enable it again | The same screen, or `Enable-ADAccount -Identity <username>`. |
| Change the role | Move the account to another `FORAF-*` group. The role changes at the next sign-in. |

Disabling from the application also closes the sessions that `ms-auth` holds for that person. Disabling directly in the
directory does not: it only stops the next sign-in. A token that was already issued stays valid for the other
microservices until it expires (24 hours), because they validate it with the public key only.

### Who may change an account

The administrator changes the state of an account from the application. `ms-auth` binds to the directory as that
administrator for the one operation (it asks for their password each time and never keeps it), so no service account
exists and the directory decides what is allowed. The seed script gives the group `FORAF-Administrators` one right:
writing the `userAccountControl` flag of the user objects below `OU=Users,OU=FORAF`. Nobody else can change it, and the
administrator is never listed or disabled from the application.

### What happens to a person who is already inside

Disabling an account closes its sessions in `ms-auth`, and the desktop of that person learns it through a session
stream (`GET /api/auth/staff/session/stream`, server-sent events). `ms-auth` checks the open sessions against the
database every few seconds and sends one `session-ended` event, so the application returns to the sign-in screen
within seconds with a notice, without reloading. If the connection drops, the desktop reconnects and checks the
session again.

## Limitations of QA

- **LDAP without TLS.** The bind travels in plain text on port 389 inside the private network. LDAPS needs a
  certificate and is not set up.
- **Cost.** The directory and the instance bill about 0.12 USD per hour for the directory, around 3 USD per day, even
  when the Learner Lab session is over. Turn the switch off (`ENABLE_DIRECTORY=false` and deploy) when it is not used.
- **Creation time.** A new directory takes between 15 and 40 minutes to become active, and the seed script runs
  after that.
- **Secrets in the state.** Terraform keeps the generated `Admin` password in its state, as the AWS resource requires.
- **No directory, no staff sign-in.** With the switch off, staff sign-in answers 503. Patients are not affected.
- **Learner Lab.** Creating users through the AWS directory data API is denied, which is why the accounts are created
  from the administration instance.
- **Passwords in the application.** Enabling and disabling asks the administrator for their password on every call, because
  `ms-auth` has no other credential for the directory.

## Local development and CI

`docker compose` starts `ms-auth-ldap`, an OpenLDAP server with the same accounts and groups, built from the same
`AUTH_SEED_*` variables, so the pull requests exercise the real LDAP path. It is not Active Directory: it has no
disabled-account sub-codes and it sends no continuation references. The two things that only the real directory
shows are checked in QA.

## When something fails

| Symptom | What to check |
|---|---|
| 503 for every enabled account, 422 and 403 correct | `ms-auth` logs: the line `The directory request to ... failed` names the exception. This was an AD continuation reference (`PartialResultException`), now handled by the client. |
| 503 for everybody, including wrong passwords | Directory stopped or unreachable: `aws ds describe-directories`, `AUTH_LDAP_URLS` of the task definition, and the security group rules to port 389. |
| The seed association is `Failed` | `aws ssm list-command-invocations` and `get-command-invocation` on the administration instance show the script error. |
| A disabled account can still sign in | `ms-auth` is running an old task. Compare the task definition with the latest deployment and check the ECS service events. |
| A deployment of `ms-auth` stays `IN_PROGRESS` | With one task, ECS needs room for a second one: the Fargate services use minimum 100 % and maximum 200 %. |
| A new password does not work yet | The association has not run since the deployment; start it with `aws ssm start-associations-once`. |
