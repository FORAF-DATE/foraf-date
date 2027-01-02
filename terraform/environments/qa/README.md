# Terraform for the FORAF-DATE QA environment

Infrastructure as Code for the FORAF-DATE QA environment in AWS.

## Overview

The QA environment is defined in this folder (`terraform/environments/qa/`). It creates:

| Component | Description |
|-----------|-------------|
| **VPC** | Single VPC in `us-east-1` with public and private subnets |
| **RDS** | Seven PostgreSQL 16.16 instances for `ms_auth`, `ms_patients`, `ms_medp`, `ms_srvc`, `ms_appt`, `ms_mrec` and `ms_cord` |
| **ECR** | Docker registries for the six backend service images and the RabbitMQ and Kafka images |
| **ECS Fargate** | One service per backend (`ms-auth`, `ms-patients`, `ms-medical-professionals`, `ms-service-catalog`, `ms-appointments`); two tasks each, scaling between one and two, except `ms-appointments` with one |
| **EC2** | RabbitMQ, Kafka, n8n (optional) and Nginx (when published) instances |
| **ElastiCache** | One Redis 7 node shared by the services that need it |
| **ALB** | Internal Application Load Balancer with API routing and a frontend default target |
| **API Gateway** | HTTPS REST API with VPC Link V2 for the frontend and APIs |
| **WAF** | Web Application Firewall |
| **S3** | Private versioned frontend artifacts and public native-client downloads |

The application subnets are named `foraf-date-qa-private-app-subnet-1` and `foraf-date-qa-private-app-subnet-2`. Their route table has no internet route. RDS manages the master passwords in AWS Secrets Manager.

The regional API Gateway REST API serves HTTPS at stage `qa` and forwards the root and SPA paths through VPC Link V2 to the internal ALB. Its `/api/{proxy+}` route remains dedicated to backend APIs. The ALB listens on private HTTP port `80`, routes `/api/patients*` to `ms-patients` on `8081`, `/api/auth*` to `ms-auth` on `8080` `/api/v1/medical-professionals/*` to `ms-medical-professionals` on `8082` and the catalog paths (`/api/v1/services`, `specialties`, `specialists`, `catalog`) to `ms-service-catalog` on `8083`, and sends other paths to Nginx. Nginx serves the SPA from a versioned artifact in a private S3 bucket. The web build uses `/qa/` as its base path, keeping browser pages, API requests, cookies, and the service worker on the API Gateway origin. Native clients use the HTTPS API Gateway URL and configured CORS.

AWS assigns the API Gateway `execute-api` ID when the REST API is created; Terraform cannot set or reserve that ID. The hostname remains stable while the same REST API resource is retained in the remote Terraform state. A full destroy followed by a new apply creates a new API and therefore a new `execute-api` hostname. To keep a URL stable across full rebuilds, configure an API Gateway custom domain backed by an ACM certificate and DNS record. Add that after the application domain is available. Do not use a hard-coded API ID as a Terraform setting: it cannot make AWS recreate the same generated ID.

## MedicalProfessionals, ServiceCatalog and shared messaging

`ms-medical-professionals` has its own ECR repository, RDS instance, target group (`foraf-date-qa-ms-medp-tg`, shortened because of the 32-character limit) and listener rule, like the other services. Every backend, including `ms-auth` and `ms-patients`, runs two Fargate tasks (1 vCPU, 2 GB each; Fargate requires at least 2 GB with 1 vCPU): a failed task is replaced while the other one keeps serving, and a deployment starts the new tasks before it stops the old ones (minimum healthy percent 100, maximum 200).

`ms-service-catalog` is set up the same way (`foraf-date-qa-ms-srvc-tg`, its own RDS). The two services call each other through the internal ALB; the catalog gRPC port and `/actuator/prometheus` are not routed. The catalog migrations load the eleven initial services, and the standard price starts at 0.00.

Their target groups check `/actuator/health/liveness`, so a Redis or RabbitMQ outage does not make ECS replace their tasks. A healthy target therefore does not prove those connections; `/actuator/health` on the task does.

`modules/shared` creates what both services use (and the Kafka broker, described below):

- **Redis:** one `cache.t3.micro` ElastiCache node, reachable only from the services listed in `local.messaging_services`.
- **RabbitMQ:** one `t3.micro` with a fixed private IP (Amazon MQ is not available in the lab). Its password is generated into the `foraf-date-qa/rabbitmq` secret. The private instances have no internet access, so `scripts/ci/publish-broker-image.sh` copies the image to ECR. Messages still queued are lost if the instance is replaced.

The `/api/v1/medical-professionals/{proxy+}` API Gateway route streams responses (`response_transfer_mode = "STREAM"`) so the live availability stream is not buffered.

`/api/v1/services/stream` and `/api/auth/staff/session/stream` have their own streaming routes too (`aws_api_gateway_integration.stream`): only those two paths, so every other request under them keeps using the shared `/api/{proxy+}` route.

### Rate limiting

The QA API Gateway limits the requests per second, with a stricter limit on the sign-in routes. See [Rate limit](../../../docs/rate-limit.md).

Besides the Fargate tasks, QA runs up to four EC2 instances: RabbitMQ, Kafka, the web server and n8n (plus the administration instance when the directory is on).

## Appointments, Kafka and the calls between services

`ms-appointments` (port `8084`, database `ms_appt`) runs **one** task: its live updates are kept in memory, so two tasks would not tell every screen about a change, and a deployment leaves it briefly with a second task that the open streams do not follow. Its `/api/v1/appointments/{proxy+}` route streams responses.

Kafka is one `t3.small` with a fixed private IP (Amazon MSK is not allowed in the lab), without TLS or authentication: only the security groups of `ms-medical-professionals` and `ms-appointments` reach port `9092`. Messages still queued are lost if the instance is replaced. `MEDP_SCHEDULE_EVENTS_ENABLED` is on, so blocked days and hours reach the appointments.

The services call each other on `/internal/v1` through the internal load balancer, with shared secrets that Terraform generates into `foraf-date-qa/internal`. API Gateway answers `404` to `/internal`.

## Frontend and Downloads

The frontend module (`modules/clients/frontend/`) configures:
- **Private versioned artifact bucket** for the Vite build, readable by the EC2 instance profile
- **Public download bucket** (`foraf-date-qa`) for the Android APK and Desktop installer only
- **Automatic build and publishing** during `terraform apply` (when backend is deployed)

The public download bucket defaults to `foraf-date-qa` (`frontend_bucket_name`). The private artifact bucket is named `foraf-date-qa-web-artifacts-<AWS_ACCOUNT_ID>`. The account SCP denies `s3:GetBucketObjectLockConfiguration`, so the module creates both buckets with the AWS CLI rather than `aws_s3_bucket`. A destroy-time provisioner empties and deletes them during `terraform destroy`. Terraform manages encryption and access policies; only `/downloads/*` is publicly readable in the download bucket. The private bucket grants the EC2 instance role access only to versioned web artifacts. Because those provisioners only run when Terraform creates or replaces the resource, the QA deploy workflow checks both buckets before every `terraform apply` and recreates them when the environment was cleared outside Terraform.

### Publishing during apply

The module publishes during `terraform apply` when `backend_image_tags` is configured:

1. Builds SPA with `/qa/` and same-origin QA API paths
2. Uploads the versioned build to the private S3 artifact bucket
3. Starts or replaces the private Nginx instance, which downloads the artifact through the S3 VPC endpoint
4. Uploads Android APK to `/downloads/android/app.apk`
5. Uploads Windows installer to `/downloads/desktop/installer.exe`

The APK and installer are required when native downloads are enabled. If either file is missing, the apply fails with build commands. Build them before publishing (see [README](../../../README.md#build-client-applications-locally)); set `CAPACITOR_SERVER_URL` to the deployed API Gateway URL before building the APK, which loads the web app from there, and the `VITE_*_API_BASE_URL` variables before building the installer.

Set `frontend_upload_enabled = false` to create the buckets without publishing the web build or starting the frontend instance.

This boolean is also the plan-time switch for creating the Nginx security group, instance, and target group. The versioned S3 artifact prefix is computed during apply, so it is passed to Nginx as configuration and must not be used to decide Terraform resource counts.

The ingress module consumes the frontend bucket and artifact prefix through its inputs, which provides the required dependency ordering. Do not add a module-wide `depends_on` on `module.frontend`; it can create a dependency cycle when Terraform replaces the frontend publishing resource.

### QA URLs

```powershell
# Get QA URLs
terraform -chdir=terraform/environments/qa output -raw frontend_site_url
terraform -chdir=terraform/environments/qa output -raw frontend_android_download_url
terraform -chdir=terraform/environments/qa output -raw frontend_desktop_download_url
terraform -chdir=terraform/environments/qa output -raw api_base_url
```

**Notes:**
- `frontend_site_url` is the HTTPS API Gateway stage URL, not an S3 website endpoint.
- `frontend_site_url` contains an AWS-generated API ID and is not stable across a full destroy/recreate. Use an API Gateway custom domain for a stable public URL.
- Do not upload secrets or private files to the artifact bucket.
- The `Deploy QA` workflow strips spaces and line breaks around `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` and `AWS_SESSION_TOKEN` before any AWS call (`scripts/ci/trim-aws-credentials.sh`), and stops with a clear message when the key or the secret is empty. A line break pasted with a secret no longer breaks a deployment.
- CORS origins for native clients are configured in `backend.auto.tfvars`.

### Manual publish

Publishing the SPA requires both uploading its artifact and replacing the Nginx instance so it loads the new version. Run the deployment script instead of syncing files directly:

```powershell
.\terraform\environments\qa\scripts\publish-frontend.ps1
```

`publish-frontend.ps1` wraps `terraform apply`, verifies that both native artifacts exist, and prints the URLs above. It does not build the APK/EXE. Use a signed release APK for distribution; the current `app-debug.apk` is for QA. The Windows installer is unsigned.

To create a QR code that downloads the published APK:

```powershell
$apkUrl = terraform -chdir=terraform/environments/qa output -raw frontend_android_download_url
.\scripts\start-mobile.ps1 -ApkUrl $apkUrl -NoOpen
```

## Staff directory (Active Directory)

`modules/directory/` creates the AWS Managed Microsoft AD directory `foraf.local` (Standard edition, one domain controller in each application subnet) that will hold the staff accounts. It is controlled by `enable_directory`, which is `false` by default, so a normal deployment neither creates nor bills it.

- **Cost and time:** the Standard edition costs about 0.12 USD per hour (around 3 USD per day) and takes 20 to 40 minutes to reach `Active`. The deploy workflow reads it from the `ENABLE_DIRECTORY` variable of the GitHub `QA` environment (`true` creates it on the next deployment, anything else or no variable keeps it off); a manual apply uses `enable_directory`. Turn it on only when you need it and set it back to `false` to destroy it. Destroying the directory deletes its accounts and groups.
- **Administrator password:** Terraform generates it and stores it in the secret `foraf-date-qa/directory/admin` (user `Admin`). The `aws_directory_service_directory` resource keeps every argument, password included, in the Terraform state, which lives in the private encrypted state bucket. This is a limitation of the resource.
- **Network:** AWS creates and owns the controllers security group. Its inbound rules only admit the VPC range and the controllers have no public address, so the directory cannot be reached from the Internet. The module also opens LDAP (389, TCP and UDP) from the `ms-auth` security group; LDAPS is not enabled in QA.
- **Accounts and administration instance:** the learner lab denies the Directory Service Data API, so a Windows Server 2022 instance (`t3.medium`, about 0.05 USD per hour, no public address) creates the directory objects. It exists only while `enable_directory` is on, and the switch also adds the SSM interface endpoints (`ssm`, `ssmmessages`, `ec2messages`). An SSM association runs `modules/directory/scripts/seed-directory.ps1` every 30 minutes. The script is repeatable: it creates the `FORAF` organizational units, the groups `FORAF-Administrators`, `FORAF-Receptionists` and `FORAF-Specialists` (the built-in `Administrators` group already exists), a fine-grained password policy (14 characters, complexity, lockout after 5 attempts for 30 minutes) and the four staff accounts, then joins the instance to the domain.
- **Staff usernames and passwords:** the script reads them from the staff seed secret (`auth_staff_seed_secret_arn`, the same `AUTH_SEED_*` keys that `ms-auth` uses today), so nothing is generated or stored in the repository or the state, and the accounts keep the QA credentials. The directory cannot be enabled without that secret. The secret is the source of truth: when a password changes in GitHub and the deployment updates the secret, the next run of the script resets the password of the enabled account in the directory and unlocks it. A disabled account is left untouched, so disabling it in the directory keeps working.
- **Read-only account for ms-auth:** the module stores a generated password in the secret `foraf-date-qa/directory/reader` and the seed script creates the account `svc.msauth` from it (no group, password never expires). `ms-auth` receives it as `AUTH_LDAP_SERVICE_USERNAME` and `AUTH_LDAP_SERVICE_PASSWORD` to check, every few hours, that the staff with open sessions are still enabled.
- **Directory notices:** `modules/directory-events/` sends the directory log to CloudWatch (`/aws/directoryservice/<directory id>`, with the resource policy the directory needs) and a subscription filter invokes the Node.js function `foraf-date-qa-directory-notice` in the VPC for the events `4725`, `4726` and `4729`. The function posts the notice to a separate internal listener of the load balancer (port `8081`, reachable only from the function's security group) with the secret `foraf-date-qa/directory/notice-secret`, which `ms-auth` receives as `AUTH_INTERNAL_SHARED_SECRET`. Notices that fail after the retries wait in the SQS queue `foraf-date-qa-directory-notice-undelivered`. Two alarms notify the alerts topic: a message in that queue and an error of the function. The `archive` provider zips the function; its tests run with `node --test` in `modules/directory-events/lambda` and in the `build` job of the CI workflow.
- **Check the run:** in Systems Manager, State Manager shows the association `foraf-date-qa-directory-seed`; the output of each run is in Run Command history.

## Directory structure

```text
terraform/
└── environments/
    └── qa/
        ├── *.tf                  # main.tf connects modules; provider, variables, outputs, and migrations
        ├── modules/
        │   ├── fargate-service/ # One ECS Fargate service per backend (cluster and wiring in fargate.tf)
        │   ├── clients/
        │   │   ├── downloads/   # Terraform root for the CI-published APK and installer
        │   │   └── frontend/    # Private frontend artifact and public downloads
        │   ├── database/
        │   ├── directory/       # AWS Managed Microsoft AD for the staff (off by default)
        │   ├── ingress/         # ALB, API Gateway, WAF and the Nginx instance
        │   ├── n8n/
        │   ├── network/
        │   └── shared/          # Redis and RabbitMQ
        └── scripts/              # Local deployment, publishing, and teardown commands
```

The QA infrastructure and the download publisher keep their existing S3 state keys, `foraf-date/qa/terraform.tfstate` and `foraf-date/qa/downloads.tfstate`. Terraform runs the downloads configuration directly from `environments/qa/modules/clients/downloads/`. The directory move preserves the Terraform module names and resource addresses.

Each Terraform-managed resource that supports tags has a descriptive `Name` starting with `foraf-date-qa`. The subnets are named `foraf-date-qa-private-db-subnet-1` and `foraf-date-qa-private-db-subnet-2`. The route table, RDS subnet group, and security groups have names that describe their roles. Subnet-to-route-table associations are identified by the IDs of the resources they connect.

## Instance replacement

An apply replaces a backend task only when its task definition changes: a new image digest, different environment, or different secret references. ECS reads the secrets (database, RabbitMQ, JWT key, staff seed or webhook) when a task starts and Terraform never reads their values, so a secret rotated outside Terraform, such as the RDS password, is picked up by the next task start: run `aws ecs update-service --cluster foraf-date-qa-fargate --service <service> --force-new-deployment`.

### Backends on ECS Fargate

The eight backends run on ECS Fargate. `fargate.tf` creates the `foraf-date-qa-fargate` cluster and one `modules/fargate-service` per backend; ECS reads every secret at start, and the tasks register in the `ip` target groups of the ingress (`-ip-tg`, plus the gRPC group of the catalog). The tasks use `LabRole` as execution and task role. The signing key policy admits requests that come through this VPC (`aws:SourceVpc`), so the `ms-auth` task can read it. The private network has no NAT, so the VPC endpoints (`ecr.api`, `ecr.dkr`, `secretsmanager`, `logs` and S3) carry every call the tasks make. Logs go to `/ecs/foraf-date-qa-<service>` for seven days. RabbitMQ, n8n and the web server remain EC2 instances.

MS-Clinical-Orders keeps the orders and their result files in the private bucket `foraf-date-qa-orders-<account>`, which the deploy workflow creates before the apply; `clinical-orders.tf` blocks public access and lets the web send and read files with signed addresses. It scales from 1 to 2 tasks: each task takes every order event on a RabbitMQ queue of its own, so live updates reach the screens of both.

#### Autoscaling

All backends except `ms-appointments` scale on CPU with Application Auto Scaling (`modules/fargate-service/autoscaling.tf`): target tracking on `ECSServiceAverageCPUUtilization` at 70 %, between 1 and 2 tasks (`autoscaling_min_capacity` and `fargate_max_tasks` in `fargate.tf`), adding a task after 60 s and removing one after 300 s. Those services are created with two tasks (`desired_count`) and scales in to one when it is idle, so at low load there is no spare task. The long gRPC connections of `ms-medical-professionals` to `ms-service-catalog` stay on the task they opened, so a new catalog task only receives new connections.

- The service ignores `desired_count` after creation, so `terraform apply` does not reset the task count. To change the fixed count of a service, change it in the console or temporarily remove the lifecycle rule.
- Set `autoscaling_max_capacity` to 0 on a service to turn scaling off for it; it then keeps `desired_count` tasks.
- The `degraded` alarm compares the healthy targets with the scaling minimum, so it is not created while the minimum is 1 (the `no-healthy-task` alarm already covers that case).
- Each extra task uses 1 vCPU. The lab does not allow reading the Fargate quota, so a service that cannot place a task shows `unable to place a task` in its ECS events instead of failing the deployment.
- The lab allows registering the scalable target; AWS created the `AWSServiceRoleForApplicationAutoScaling_ECSService` role on the first registration (checked on 2026-12-19).

### gRPC between MedicalProfessionals and ServiceCatalog (FOR-233)

`modules/ingress/grpc.tf` creates an internal Application Load Balancer on port 9093 with an HTTPS listener and a gRPC target group (`foraf-date-qa-ms-srvc-grpc-h2-tg`). It balances each gRPC call, so a second catalog task receives calls as soon as it is healthy and a task that leaves receives nothing new. A Network Load Balancer balanced per connection and kept every call of MedicalProfessionals on one catalog task.

The listener needs a certificate: Terraform creates a self-signed one for `ms-service-catalog.foraf.internal` (`tls` provider) and imports it into ACM. MedicalProfessionals receives the public certificate in `MEDP_SERVICE_CATALOG_GRPC_CA_B64` and the name in `MEDP_SERVICE_CATALOG_GRPC_AUTHORITY`, connects with TLS to the load balancer address and trusts only that certificate. The private key stays in the Terraform state. Without those variables (local Docker Compose, tests) the channel is plain text and talks to the catalog directly. The target group health check calls `/AWS.ALB/healthcheck`, which the catalog answers with `UNIMPLEMENTED`; any gRPC status counts as healthy.

### Instances that went down (FOR-218)

- **Cause found.** The Auto Scaling activity history showed repeated `Client.InternalError: Client error on launch` cancellations in every backend group, and the instances kept failing to launch from 2026-12-18. The EC2 root volume encryption could not be used at launch even with a customer-managed key.
- **Fix.** The backends moved to ECS Fargate, which does not launch EC2 instances, so the Auto Scaling groups, their launch templates and the EBS key were removed.
- **Standalone instances.** RabbitMQ, the web server and n8n now have CloudWatch alarms that recover the instance on a failed system check and reboot it on a failed instance check (`environments/qa/alarms.tf`).
- **Deployment.** An `aws_ec2_instance_state` resource with `state = "running"` sits next to RabbitMQ, the web server and n8n, so a stopped instance shows up in the plan as drift and the apply starts it again. The backends run on Fargate, where ECS replaces failed tasks by itself, so a Redis, RabbitMQ or database outage never causes a replacement loop. The smoke test repeats its read requests while a service answers 502, 503 or 504.

## Alarms

`alarms.tf` creates the `foraf-date-qa-alerts` SNS topic and a low storage alarm for each database (below 2 GiB). Each backend except `ms-appointments` runs two tasks (`desired_count`), spread over both availability zones, with CPU scaling between 1 and 2 tasks (see Autoscaling above); alarms notify the topic instead: ECS CPU above 80 % and memory above 85 % (5 minutes), no healthy target for 3 minutes (every task is stopped or failing its health check), fewer healthy targets than tasks for 5 minutes (`degraded`: a spare is missing, and the delay keeps a rolling deployment from raising it), and ten or more `5xx` responses from the task in 5 minutes. The catalog also alarms when its gRPC target group has no healthy target, and the ALB alarms on ten or more `5xx` generated by the load balancer itself. The receipt PDF function has two alarms: a request waiting more than 5 minutes in its queue (for example because its trigger is disabled) and any message in its dead-letter queue. Container Insights is off, so a stopped task shows up as the missing healthy target and not as a running-task count.

Set the `ALARM_EMAIL` variable in the GitHub `QA` environment (`alarm_email` for a manual apply) to subscribe an address, then accept the confirmation message that AWS sends. Without it the topic has no subscribers.

## What each file in this folder is

Everything next to `modules/` and `scripts/` is the root of the QA stack: Terraform reads all the `.tf` files of this folder as one configuration and wires the modules together. Terraform ignores the file names, so they only matter to the reader; the table below groups them by purpose. None of them belongs to a module.

| Group | File | What it defines |
|-------|------|-----------------|
| Base | `providers.tf` | Terraform and provider versions, region and default tags. It has no backend: the state backend is configured at `init` time |
| Base | `variables.tf` | Every input variable of the stack, with its default |
| Base | `outputs.tf` | The values printed after an apply and read by the workflow |
| Infrastructure | `main.tf` | The calls to the `network`, `database`, `shared`, `n8n`, `frontend`, `directory` and `directory_events` modules |
| Infrastructure | `ingress.tf` | The call to the `ingress` module (load balancers and API Gateway routes) |
| Backends | `fargate.tf` | The ECS cluster and the six backend services on Fargate (`fargate_service` module) |
| Backends | `jwt.tf` | The policy that lets the services read the JWT signing key secret (the key itself is created by `scripts/ci/configure-qa-jwt.sh`) |
| Operation | `alarms.tf` | The alerts topic and the CloudWatch alarms |
| Operation | `moved.tf` | `moved` blocks that keep the state valid after a resource changed address |

`ci_backend.tf` is generated by `scripts/ci/init-backend.sh` (it is git-ignored) and connects Terraform to the S3 state of your account. `terraform init` also creates `.terraform/` (ignored); `.terraform.lock.hcl` is committed. Plans, `*.tfvars` with secrets and any `terraform.tfstate*` are local leftovers: they are ignored by git and safe to delete, because the real state lives in S3.

## Scripts layout

The scripts live in two folders, so it is clear who runs what:

| Folder | Who runs it | Scripts |
|--------|-------------|---------|
| `scripts/ci/` | The `Deploy QA` workflow, and you when you reproduce a step by hand | `trim-aws-credentials.sh`, `trim-env.sh`, `resolve-names.sh`, `lab-env.sh`, `init-backend.sh`, `ensure-bucket.sh`, `configure-qa-jwt.sh`, `configure-qa-staff.sh`, `check-qa-vpc.sh`, `images.sh`, `publish-broker-image.sh`, `verify-qa.sh`, `session_cookies.py` |
| `scripts/local/` | Only you, from your machine | `start.sh`, `recover.sh`, `destroy.sh`, `empty-frontend.sh`, `publish-frontend.ps1` |

The local scripts call the shared ones in `scripts/ci/` (`lab-env.sh` and `init-backend.sh`), so a local run and the workflow use the same state bucket and the same names. The n8n module reads its files from `integrations/n8n/`, which the local Docker Compose setup also uses, so that folder stays outside `terraform/`.

## Run the scripts

On Windows, open Git Bash and run the script you need from the repository root. The QA deployment and destroy scripts use the `default` profile and `us-east-1`.

```bash
bash terraform/environments/qa/scripts/local/start.sh
```

`start.sh` runs `terraform init`, `terraform validate`, and `terraform plan`. Review the plan and type `yes` to apply it. The script displays the QA outputs after the apply succeeds. On empty state it bootstraps the network, RDS, ECR, and frontend bucket without backend images, even if `backend.auto.tfvars` already contains image tags. After that bootstrap, build and push each image with `images.sh <service> <tag> --write-tfvars`, then run `start.sh` again.

Before generating or applying the plan, `start.sh` looks for a VPC named `foraf-date-qa` in `us-east-1`. If it finds one, the script proceeds only if the VPC ID is recorded in the QA state. The script stops if multiple VPCs match or AWS rejects the lookup. Use this script to enable the check and use shared state before deploying from another machine or from CI.

To run the same steps without the script (`init-backend.sh` connects Terraform to the S3 state of your account, the same one the deploy workflow uses; `lab-env.sh` exports the account-scoped names):

```bash
cd terraform/environments/qa
source scripts/ci/lab-env.sh
bash scripts/ci/init-backend.sh
terraform validate
terraform plan "-out=qa.tfplan"
terraform apply "qa.tfplan"
terraform output
```

### Recover after the lab was switched off

```bash
bash terraform/environments/qa/scripts/local/recover.sh
```

`recover.sh` checks the databases, Redis, the directory, the NAT gateway, the EC2 instances (stopped or failing their status check), the RabbitMQ, Kafka and n8n containers (through SSM, only where it is available), the backend services and their target groups, the receipt PDF function (trigger, bucket notification, dead-letter queue) and, from outside, the website and one route of each service. It repairs, only after you type `yes`, what is stopped, hung, short of tasks or disabled; then it checks again after 3 minutes. If something is still wrong or missing, it offers (type `deploy`) to copy your AWS credentials to the `QA` secrets of GitHub and rerun the last QA deployment, which needs the GitHub CLI signed in. It exits with 1 while something is wrong.

To delete the environment:

```bash
bash terraform/environments/qa/scripts/local/destroy.sh
```

`destroy.sh` connects Terraform to the remote state of the current AWS account (the same one the deploy workflow writes) and runs `terraform destroy`. If that state is empty it says so and stops. Terraform shows which resources it will delete and asks for confirmation. The state bucket, the JWT signing secret and its public-key parameter, and the staff seed secret are not managed by Terraform and survive the destroy.

To run the same steps without the script:

```bash
cd terraform/environments/qa
source scripts/ci/lab-env.sh
bash scripts/ci/init-backend.sh
printf '%s\n' 'backend_image_tags = null' 'backend_image_tag = null' 'n8n_enabled = false' 'frontend_native_downloads_enabled = false' > destroy.tfvars
terraform destroy -var-file=destroy.tfvars
rm destroy.tfvars
```

### Destroy locally and deploy again from the CI

This is the cycle to follow when a lab ends or you want a clean account:

1. Open the new lab and update the three temporary values in `%USERPROFILE%\.aws\credentials` (`default` profile).
2. Run `bash terraform/environments/qa/scripts/local/destroy.sh`. It uses the same S3 state as the workflow, so it destroys what the workflow created. If the state is empty, it says so and stops.
3. Run the `Deploy QA` workflow from GitHub. It creates the missing buckets, repositories, secrets and images again and applies the infrastructure.

What a destroy does **not** delete, on purpose:

| Resource | Why it stays | What to do |
|----------|--------------|------------|
| State bucket `foraf-date-qa-tfstate-<account>` | It holds the state that the destroy itself reads | Delete it by hand only when you leave the account for good |
| JWT secret `foraf-date-qa/auth-jwt-signing-key` and SSM parameter `/foraf-date/qa/jwt/public-key-b64` | `configure-qa-jwt.sh` creates them outside Terraform, and keeping them keeps the sessions valid | If you delete the secret by hand, use `--force-delete-without-recovery`; otherwise it stays "scheduled for deletion" and the next deploy fails |
| Secret `foraf-date-qa/staff-seed` | `configure-qa-staff.sh` writes it from the GitHub secrets | It is rewritten on every deploy |
| `downloads` module state (`foraf-date/qa/downloads.tfstate`) | It has its own state key | It recovers by itself on the next deploy |

A local `backend.auto.tfvars` (written by `images.sh --write-tfvars`) is loaded automatically and may carry old image tags. `destroy.sh` overrides the tags with `-var`, but delete the file if you plan to run `terraform plan` by hand in a new account.

To empty the frontend bucket without deleting the bucket itself, run:

```bash
bash terraform/environments/qa/scripts/local/empty-frontend.sh
```

The script previews the objects to be removed and requires you to type the bucket name (`foraf-date-qa-<account id>` by default) to confirm. It uses the `default` AWS profile and `us-east-1`; set `AWS_PROFILE`, `AWS_REGION`, or `FRONTEND_BUCKET_NAME` before running it to override those defaults. This permanently deletes the bucket's objects, including files under `downloads/`.

From PowerShell, call Git Bash directly if `bash` opens WSL. Run the command for the operation you want.

```powershell
& 'C:\Program Files\Git\bin\bash.exe' 'terraform/environments/qa/scripts/local/start.sh'
& 'C:\Program Files\Git\bin\bash.exe' 'terraform/environments/qa/scripts/local/destroy.sh'
& 'C:\Program Files\Git\bin\bash.exe' 'terraform/environments/qa/scripts/local/empty-frontend.sh'
```

If your AWS Academy session has expired, select **Start Lab** in the same Learner Lab. Open **AWS Details → AWS CLI** and update the three temporary credential values in the `[default]` section of `%USERPROFILE%\.aws\credentials`. Save the file and rerun the script.

The following sections show the equivalent manual commands in PowerShell.

## 1. Set up PowerShell

Change to the QA environment directory. Use your configured AWS CLI profile and check which account it points to.

```powershell
Set-Location '.\terraform\environments\qa'
$env:AWS_PROFILE = 'default'
aws sts get-caller-identity --region us-east-1
terraform init
terraform validate
```

The default instance class is `db.t3.micro`. Check whether RDS offers it for this PostgreSQL version with `gp3` storage.

```powershell
aws rds describe-orderable-db-instance-options --engine postgres --engine-version 16.16 --db-instance-class db.t3.micro --region us-east-1 --query "OrderableDBInstanceOptions[?StorageType=='gp3'].DBInstanceClass" --output text
```

If the query returns no options, verify a compatible class and pass `"-var=db_instance_class=CLASS"` when generating the plan.

## 2. Review the plan and create resources

```powershell
terraform plan "-out=qa.tfplan"
```

With empty state and backend compute disabled, the first plan should add the VPC, six subnets, eight ECR repositories, five RDS instances with `publicly_accessible = false`, and the frontend artifact and download buckets. The web artifact bucket is private; no S3 website endpoint is created. `start.sh` ignores configured image tags during this bootstrap; a manual plan with `backend.auto.tfvars` must override `backend_image_tags`, `backend_image_tag`, and `n8n_enabled`. If QA already contains the original VPC and RDS resources in Terraform state, verify that the plan adds the missing resources without replacing the existing ones. If the plan matches, apply the saved plan.

```powershell
terraform apply "qa.tfplan"
```

This step creates AWS resources and may incur charges. Terraform does not create IAM roles; the tasks and EC2 instances use the existing `LabRole`. When it finishes, view the VPC ID and the RDS endpoints.

```powershell
terraform output
```

## 3. Publish images and deploy the backend and ingress

Apply the first plan so the ECR repositories exist. With Docker running, build and push each image from the repository root, giving every service its own tag. The script requires Git Bash and the AWS CLI.

```bash
bash terraform/environments/qa/scripts/ci/images.sh ms-auth qa-v1 --write-tfvars
bash terraform/environments/qa/scripts/ci/images.sh ms-patients qa-v2 --write-tfvars
bash terraform/environments/qa/scripts/ci/images.sh ms-medical-professionals qa-v1 --write-tfvars
bash terraform/environments/qa/scripts/ci/images.sh ms-service-catalog qa-v1 --write-tfvars
bash terraform/environments/qa/scripts/ci/images.sh ms-appointments qa-v1 --write-tfvars
bash terraform/environments/qa/scripts/ci/publish-broker-image.sh rabbitmq foraf-date-qa-rabbitmq 3.13-management-alpine
bash terraform/environments/qa/scripts/ci/publish-broker-image.sh apache/kafka foraf-date-qa-kafka 3.9.1
```

Each tag is required and must be new for every build because the repositories use immutable tags. `--write-tfvars` updates only that service's entry in the `backend_image_tags` block in `terraform/environments/qa/backend.auto.tfvars`, preserving the other service tags, CORS, n8n, and other settings; after all entries exist, this enables the backend services and the ALB. Without it, the image is pushed but the backend and ingress modules stay disabled. Adding a new microservice also requires its port in `local.backend_ports`, its security-group/route entries in the network module, and an ALB listener/path rule in the ingress module; `images.sh` discovers the Dockerfile by service name, but Terraform still needs those mappings.

Review and apply the backend plan:

```bash
terraform -chdir=terraform/environments/qa plan -out=backend.tfplan
terraform -chdir=terraform/environments/qa apply backend.tfplan
```

The plan should add one ECS Fargate service per backend in the existing private application subnets, the private VPC endpoints, Redis, RabbitMQ, the internal ALB with one target group per service, WAF, and the API Gateway REST API with VPC Link V2. Tasks use the existing `LabRole`; Terraform does not create IAM roles. If the Learner Lab identity cannot create the internet gateway, load balancer, or WAF, Terraform stops; there is no partial fallback.

### Optional n8n welcome-email integration

n8n is disabled by default. To enable it, first configure `backend_image_tags` as above, then add these values to the ignored `environments/qa/backend.auto.tfvars` file. Keep the Gmail app password private; do not commit or share the file.

```hcl
n8n_enabled            = true
n8n_gmail_sender_email = "your-sender@gmail.com"
n8n_gmail_app_password = "your-gmail-app-password"
n8n_hotmail_outlook_sender_email = "your-sender@hotmail.com"
```

The plan adds a `t3.small` EC2 instance in a private subnet; it pulls the n8n image and reaches the mail providers through the NAT gateway (Gmail SMTP `465` or Microsoft Graph over HTTPS). Its security group has **no internet-facing ingress**: TCP `5678` is accepted only from `ms-patients`, and egress is limited to HTTPS `443` and SMTP `465`. The n8n editor is not exposed publicly (access it via Session Manager port forwarding when needed). Terraform uses the existing `LabInstanceProfile`, which must permit `secretsmanager:GetSecretValue` for the n8n runtime secret.

Terraform writes the Gmail app password and a generated webhook token to Secrets Manager using a write-only argument. Protect the local tfvars file, which contains the Gmail app password. Increment `n8n_credentials_version` when rotating Gmail/webhook credentials. This also rotates the webhook token and replaces the backend tasks and the n8n instance so they reload matching values.

n8n stores its database and encryption key on a separate encrypted EBS volume. Use a Nitro-based EC2 instance type, such as the default `t3.small`, so boot can identify the volume by its NVMe serial. Before the first apply against an existing QA instance, back up its n8n data directory if you need to preserve existing credentials or history. The first apply replaces the original instance and starts with a fresh volume. Later instance replacements reattach that volume. Disabling `n8n_enabled` or destroying QA deletes the volume. The volume takes its availability zone from the `application_subnet_azs` output rather than from a subnet data source, so a subnet change in the same apply no longer appears as an availability-zone change and does not replace the volume. Because the attachment uses `skip_destroy`, Terraform can drop it from state without detaching the volume; the QA deploy workflow detaches a volume that is still attached to an instance but no longer tracked in state before each apply.

#### Seed the Microsoft sender in QA

Gmail and Outlook/Hotmail are both configured; the workflow picks one by the recipient's domain. Authorize the Microsoft credential once in the local Compose n8n editor, then seed it into QA without opening the QA editor:

1. In the local Compose n8n editor, connect a **Microsoft Outlook OAuth2 API** credential (scopes `openid offline_access Mail.Send`).
2. Publish the decrypted credential to the `QA` GitHub environment:

   ```powershell
   .\scripts\publish-qa-outlook-credential.ps1 -Repository <org>/<repo>
   ```

   The script stores the credential as the `N8N_OUTLOOK_HOTMAIL_BOOTSTRAP_CREDENTIAL` secret. The Deploy QA workflow derives the runtime secret version from a hash of the n8n credential inputs, so the next deploy rewrites the secret and replaces the n8n instance and the MS-Patients tasks only when one of those inputs changed.
3. Set the rest in the `QA` environment: the `N8N_GMAIL_BOOTSTRAP_CREDENTIAL`, `N8N_GMAIL_SENDER_EMAIL` and `N8N_HOTMAIL_OUTLOOK_SENDER_EMAIL` secrets and the `N8N_ENABLED=true` variable.
4. Run **Deploy QA**, confirm the workflow is active and run the QA welcome smoke test to verify delivery.

The credential is imported only when n8n does not already have it. Later deploys, instance replacements, and container restarts leave the stored credential alone, so a token that n8n refreshes is never overwritten. For a direct Terraform deployment, set `n8n_outlook_bootstrap_credential` to the exported JSON.

The NAT gateway (billed by the hour while it exists, also with the lab stopped) and its public IPv4 address, the n8n instance, EBS storage, Secrets Manager secret and outbound data can incur charges.

## Bastion host

The only SSH entry to the private network. It is created only when both values are set, as variables of the `QA` GitHub environment (or in Terraform for a direct deployment):

| Variable | Value |
|---|---|
| `BASTION_ALLOWED_CIDRS` | Administrator addresses, such as `["203.0.113.7/32"]` |
| `BASTION_PUBLIC_KEY` | Public key, such as the content of `~/.ssh/foraf_bastion.pub` (create it with `ssh-keygen -t ed25519 -f ~/.ssh/foraf_bastion`) |

```text
administrator --22/tcp, allowed CIDRs--> bastion (public subnet, Elastic IP)
                                            |-- 22/tcp   --> n8n, RabbitMQ, Kafka (EC2)
                                            |-- 5678, 15672, 9092/tcp --> n8n editor, RabbitMQ panel, Kafka
                                            |-- 80/tcp   --> internal load balancer
                                            |-- 389/tcp  --> Active Directory (when enabled)
                                            |-- 5432/tcp --> PostgreSQL (RDS)
                                            '-- 6379/tcp --> Redis (ElastiCache)
```

The Fargate backends take no SSH. Passwords and root login are refused, idle shells close after 10 minutes and logins are in `journalctl -u sshd` on the bastion. The private key never leaves your machine.

Tunnel to a database (then connect to `localhost:15432`):

```bash
ssh -i ~/.ssh/foraf_bastion -N -L 15432:<rds endpoint>:5432 ec2-user@<bastion_public_ip>
```

`scripts/qa-tunnel.ps1` does this without copying any address: it reads them from AWS and opens the tunnels. Use `all`, one or several of `postgres`, `redis`, `n8n`, `rabbitmq`, `balancer` and `directory`, or `shell-bastion`, `shell-n8n`, `shell-rabbitmq` and `shell-kafka` for a terminal:

```powershell
.\scripts\qa-tunnel.ps1 all
```

The same `-L` option reaches the other services. Private addresses are fixed; the load balancer is `terraform output internal_alb_url`:

| Service | Tunnel | Then open |
|---|---|---|
| n8n editor | `-L 5678:10.42.2.12:5678` | `http://localhost:5678` (the first visit creates the owner account) |
| RabbitMQ panel | `-L 15672:10.42.2.10:15672` | `http://localhost:15672`, with the user of the `foraf-date-qa/rabbitmq` secret |
| Internal load balancer | `-L 8088:<internal alb dns>:80` | `http://localhost:8088/...`; internal routes still ask for their secret |
| Redis | `-L 16379:<redis endpoint>:6379` | a Redis client on `localhost:16379` |
| Kafka | `-L 9092:10.42.2.11:9092` | Kafka answers with its private address: your client also needs `10.42.2.11` mapped to this computer. The tools inside the instance are simpler |

Shell on a private instance. Its key is sent with EC2 Instance Connect and lasts 60 seconds, so connect right away:

```bash
aws ec2-instance-connect send-ssh-public-key --instance-id <id> --instance-os-user ec2-user \
    --ssh-public-key file://~/.ssh/foraf_bastion.pub
ssh -i ~/.ssh/foraf_bastion -o ProxyCommand="ssh -i ~/.ssh/foraf_bastion -W %h:%p ec2-user@<bastion_public_ip>" \
    ec2-user@<private ip>
```

### Test it step by step (easiest to hardest)

Needs: the QA deployment that includes the bastion (green), valid AWS credentials in the terminal and the private key `~/.ssh/foraf_bastion`. All commands are PowerShell. Not run yet: the bastion was not deployed when this was written.

### 0. Get the values (window 1)

```powershell
$key = "$HOME\.ssh\foraf_bastion"
function ip($name) { aws ec2 describe-instances --filters "Name=tag:Name,Values=$name" "Name=instance-state-name,Values=running" --query "Reservations[0].Instances[0].PublicIpAddress" --output text }
$bastion = ip "foraf-date-qa-bastion-ec2"
$db = aws rds describe-db-instances --db-instance-identifier foraf-date-qa-ms-appointments --query "DBInstances[0].Endpoint.Address" --output text
$redis = aws elasticache describe-cache-clusters --cache-cluster-id foraf-date-qa-redis --show-cache-node-info --query "CacheClusters[0].CacheNodes[0].Endpoint.Address" --output text
aws elbv2 describe-load-balancers --query "LoadBalancers[].[Type,Scheme,DNSName]" --output table
$alb = "PASTE_THE_INTERNAL_APPLICATION_DNS"
```

### 1. Sign in to the bastion

```powershell
ssh -i $key ec2-user@$bastion      # answer yes the first time; leave with exit
ssh -i $key root@$bastion          # must be refused
```

### Open the tunnels (for steps 2 to 6)

The command stays silent while it works. Stop it with Ctrl+C.

```powershell
ssh -i $key -N -L 25678:10.42.2.12:5678 -L 25672:10.42.2.10:15672 -L 28088:${alb}:80 -L 25432:${db}:5432 -L 26379:${redis}:6379 ec2-user@$bastion
```

### 2. n8n

Open `http://localhost:25678`. The first visit creates the owner account.

### 3. RabbitMQ panel

Open `http://localhost:25672`. User and password, in another window:

```powershell
aws secretsmanager get-secret-value --secret-id foraf-date-qa/rabbitmq --query SecretString --output text
```

### 4. Internal load balancer

Open `http://localhost:28088/actuator/health`. Any answer from a service, even 404, proves the tunnel works.

### 5. PostgreSQL (DBeaver or pgAdmin)

Host `localhost`, port `25432`, database `ms_appt`, SSL `require`. User and password:

```powershell
$s = aws rds describe-db-instances --db-instance-identifier foraf-date-qa-ms-appointments --query "DBInstances[0].MasterUserSecret.SecretArn" --output text
aws secretsmanager get-secret-value --secret-id $s --query SecretString --output text
```

Other databases: change `ms-appointments` and `ms_appt` (`ms-auth`/`ms_auth`, `ms-patients`/`ms_patients`, `ms-medical-professionals`/`ms_medp`, `ms-service-catalog`/`ms_srvc`).

### 6. Redis

```powershell
Test-NetConnection localhost -Port 26379
```

`TcpTestSucceeded : True` means the local port is open. To read keys, use Redis Insight on `localhost:26379`.

### 7. Shell on n8n, RabbitMQ or Kafka

```powershell
$name = "foraf-date-qa-rabbitmq"   # or foraf-date-qa-n8n-ec2, or foraf-date-qa-kafka
$i = aws ec2 describe-instances --filters "Name=tag:Name,Values=$name" "Name=instance-state-name,Values=running" --query "Reservations[0].Instances[0].[InstanceId,PrivateIpAddress]" --output text
$id, $private = $i -split "\s+"
aws ec2-instance-connect send-ssh-public-key --instance-id $id --instance-os-user ec2-user --ssh-public-key "file://$key.pub"
ssh -i $key -o "ProxyCommand=ssh -i $key -W %h:%p ec2-user@$bastion" ec2-user@$private
```

Run the last two together: the sent key lasts 60 seconds. Inside, try `sudo docker ps`.

### 8. Kafka

Sign in as in step 7 with `foraf-date-qa-kafka`:

```bash
sudo docker exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server 10.42.2.11:9092 --list
```

`medp.schedule.events` and `appointments.events` should appear.

### If it fails

- `Connection timed out`: your public IP changed; update `BASTION_ALLOWED_CIDRS` and deploy again.
- `Permission denied (publickey)`: the key is not the one in `BASTION_PUBLIC_KEY`.

### Active Directory (LDAP)

Tunnel to a domain controller (`aws ds describe-directories` lists their addresses), then point an LDAP browser such as Apache Directory Studio at `localhost:10389`, without TLS:

```powershell
ssh -i $HOME\.ssh\foraf_bastion -N -L 10389:<domain controller ip>:389 ec2-user@<bastion_public_ip>
```

The read-only account is in the `foraf-date-qa/directory/reader` secret. The domain is `foraf.local`. LDAP without TLS is protected here only by the SSH tunnel.

## Payments

`payments.tf` creates what MS-Payments needs besides its Fargate task: the DynamoDB tables, the private receipts bucket, the SQS queue (with a dead letter queue) and the Lambda function that draws each receipt PDF, and the secrets. The service runs as a single task because its scheduled jobs are not shared out between tasks. Its calls to Stripe leave through the NAT gateway.

Before `terraform plan`, `apply` or `destroy`, run `bash scripts/ci/build-receipt-pdf.sh` (it needs Node and npm), and create the bucket with `bash scripts/ci/ensure-bucket.sh foraf-date-qa-receipts-<account> --private`. The deploy workflow and `scripts/local/start.sh` do both.

Stripe runs in test mode. Set these secrets in the `QA` GitHub environment before deploying:

| Secret | Value |
|---|---|
| `PAY_STRIPE_SECRET_KEY` | Test secret key (`sk_test_...`) |
| `VITE_STRIPE_PUBLISHABLE_KEY` | Test publishable key (`pk_test_...`) |
| `PAY_STRIPE_WEBHOOK_SECRET` | Signing secret (`whsec_...`) of a Stripe webhook that points to `<public API>/qa/api/v1/payments/webhooks/stripe` |

View the public API address and the target groups:

```bash
terraform -chdir=terraform/environments/qa output api_base_url
terraform -chdir=terraform/environments/qa output -json backend_target_groups
```

Wait for every target group to report healthy, replacing each ARN from the output:

```bash
aws elbv2 describe-target-health --region us-east-1 --target-group-arn TARGET_GROUP_ARN \
    --query "TargetHealthDescriptions[].TargetHealth.State" --output text
```

Then confirm that API Gateway reaches each service. Without a token both calls return `401`, which proves the path rules and the services respond; any other status means the route or the backend is unhealthy. The ALB health checks call `/actuator/health` directly on each target port, so that path is not exposed through the public listener.

```bash
curl -i "$(terraform -chdir=terraform/environments/qa output -raw api_base_url)/api/auth/patients/me"
curl -i "$(terraform -chdir=terraform/environments/qa output -raw api_base_url)/api/patients/me"
```

To update one service, build and push just its image with a new tag:

```bash
bash terraform/environments/qa/scripts/ci/images.sh ms-auth qa-v3 --write-tfvars
```

The script changes only `ms-auth` in `backend.auto.tfvars` and keeps the other services at their current tags. Each service can use a different tag. Generate a new plan and review any proposed replacements. Keep every service key in the map. The previous `backend_image_tag` setting still works as a shared default when `backend_image_tags` is absent.

List the tasks of the backends and read the logs of the one that fails to start (the log group is `/ecs/foraf-date-qa-<service>`):

```powershell
aws ecs list-tasks --region us-east-1 --cluster foraf-date-qa-fargate --service-name ms-auth
aws ecs describe-services --region us-east-1 --cluster foraf-date-qa-fargate --services ms-auth --query "services[0].events[:5].message"
aws logs tail /ecs/foraf-date-qa-ms-auth --region us-east-1 --since 15m
```

Each task pulls its image by digest and ECS injects its RDS master's credentials at startup. For this QA test, the containers use the RDS master accounts for Flyway. Start new tasks (`--force-new-deployment`) after RDS rotates them. The tasks use `LabRole`. The Learner Lab identity still needs permission to manage VPC endpoints, the internet gateway, load balancer, WAF, and the JWT secret policy. Keep `backend.auto.tfvars` alongside the QA state for future plans. On empty state, `start.sh` ignores its image tags during bootstrap. Update each service with `images.sh <service> <tag> --write-tfvars` after the ECR repositories exist.

### QA JWT configuration

The first approved **Deploy QA** run creates the signing key pair, and later runs reuse it.

The runner generates a 2048-bit RSA pair and stores the Base64 PKCS#8 private PEM in Secrets Manager as `foraf-date-qa/auth-jwt-signing-key`. It stores the Base64 X.509 public PEM in Parameter Store as `/foraf-date/qa/jwt/public-key-b64`. The signing key value stays out of GitHub settings, Terraform inputs, user data, and logs. GitHub needs the existing `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, and `AWS_SESSION_TOKEN` environment secrets; the account is read from them. Optional `QA_JWT_KEY_ID`, `QA_JWT_ISSUER`, and `QA_JWT_AUDIENCE` environment secrets default to `qa-rs256-v1`, `ms-auth`, and `foraf-date`. The runner creates the secret with a policy that denies every EC2 instance; `jwt.tf` replaces it before the instances are created with one that allows reading the key only from inside the QA VPC and denies changes from any instance. Terraform also adds the API Gateway origin to the CORS origins of `ms-auth` and `ms-patients`, so sign-in works from the first deployment.

For Terraform runs outside GitHub Actions, supply the same values to the `jwt` input object as `private_key_secret_arn`, `public_key_b64`, `key_id`, `issuer`, and `audience`. This object is required once backend image tags are enabled.

Creating the pair needs Secrets Manager `DescribeSecret`, `CreateSecret`, `PutResourcePolicy`, and `PutSecretValue`, and Parameter Store `GetParameter` and `PutParameter`. If initialization stopped after storing the private key, recovery may also need `GetSecretValue` before the final policy is applied. Initialization blocks EC2 access before uploading the private key. Terraform replaces that initial policy and also needs `GetResourcePolicy`. MS-Auth reads the secret at startup and checks that it matches the configured public key. The other services receive the public key and validate JWTs locally.

Review the Terraform plan before approving the first QA deployment. Verify patient and staff sign-in, both patient `/me` endpoints with a patient who has a profile, and the staff role restrictions. After logout, Auth and Patients should return `401` for the revoked JWT. Both should reject expired and invalid JWTs.

### QA staff accounts

Staff accounts live only in the directory, so staff sign-in needs `enable_directory` (see [Staff directory](#staff-directory-active-directory)). The deploy workflow writes the usernames and passwords of the `AUTH_SEED_*` secrets of the `QA` environment to `foraf-date-qa/staff-seed`, and the seed script creates the accounts from it. The `AUTH_SEED_*` values of the root `.env` apply to local development. How to manage the accounts is in [docs/directory.md](../../../docs/directory.md).

## 4. Delete the test resources

Run these commands from the same directory with the same AWS profile and Terraform state.

```powershell
terraform init
terraform state list
terraform destroy
```

Review the resources in state and the destruction plan. If the plan matches the QA resources you want to remove, type `yes` when Terraform asks for confirmation. Run `terraform state list` again after Terraform finishes. An empty list confirms that the state no longer contains any managed resources.

QA sets `skip_final_snapshot = true` and `delete_automated_backups = true`, so destroying RDS does not create final snapshots or retain automated backups, and the next create-and-destroy cycle cannot fail with `DBSnapshotAlreadyExists`. Set `-var="skip_final_snapshot=false"` only if you intentionally need final snapshots; in that case delete them before repeating the cycle.

Destroy also deletes the QA ECR repositories and their images, and the frontend module empties and deletes the `foraf-date-qa` bucket with its SPA and downloads. After the state is empty, keep `backend.auto.tfvars` for CORS/n8n settings: `start.sh` bootstraps without backend images, then run `images.sh <service> <tag> --write-tfvars` for each service and `start.sh` again. The file is already ignored by Git.

## Local state and GitHub Actions

Keep `terraform.tfstate` to manage or delete resources from this test. The root `.gitignore` excludes local state, saved plans, `.tfvars` files, and the generated `.terraform/` directory. Commit `environments/qa/.terraform.lock.hcl` so everyone uses the same AWS provider version.

Before deploying from GitHub Actions, configure a shared remote backend with locking. If you already created resources locally, migrate the existing state to that backend.

### Promotion workflow and branch names

`.github/workflows/promotion.yml` validates the promotion route on pull requests and runs the test suites on pushes to `QA` and `main`. Branch names are case-sensitive, so use `QA` (uppercase), not `qa`. Allowed pull-request routes are `feature/*`, `fix/*`, or `test/*` into `dev`, `dev` into `QA`, and `QA` into `main`. Keep generated files under `artifacts/`; the root `.gitignore` excludes that directory and it should never be committed.

### Deploy QA from GitHub Actions

The CI workflow calls `.github/workflows/deploy-qa.yml` after all CI jobs pass on pushes to `QA`. You can also run **Deploy QA** manually against `QA` once the workflow exists on the default branch.

- The workflow reads the AWS account from the session credentials (`scripts/ci/resolve-names.sh`) and derives the globally unique bucket names from it: `foraf-date-qa-tfstate-<account id>` for the Terraform state and `foraf-date-qa-<account id>` for the frontend. The state bucket is created, versioned and encrypted on the first run and uses `foraf-date/qa/terraform.tfstate` with S3 lockfiles. A new lab account therefore needs no bucket or account variable. Point both repositories at the same state only if they manage the same QA resources, and use a single repository for automatic deployments to that environment.
- The workflow targets the GitHub environment named `QA`. Save the QA secrets and variables there.
- CORS needs no variable: `auth_cors_allowed_origins` and `patients_cors_allowed_origins` default to the local web, Electron and Android origins, and Terraform adds the API Gateway origin of each deployment.
- After a full deployment, the workflow stores the QA links in the `QA` environment variables `QA_WEB_URL`, `QA_APK_URL` (mobile) and `QA_DESKTOP_URL`, so the README does not carry URLs that change with each lab. Writing variables needs a fine-grained personal access token with the repository **Variables: read and write** permission, saved as the `GH_VARIABLES_TOKEN` secret of the `QA` environment; without it the step is skipped and the links stay in the run summary.
- Deployment and download publication run on GitHub-hosted Ubuntu runners. Set `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, and `AWS_SESSION_TOKEN` as secrets in the selected GitHub environment. All three values must come from the same AWS Academy session. Refresh them together when the session expires. Restrict the GitHub environment's deployment branch to `QA`.
- The workflow reads the backend service names from Terraform's port map. Each image tag is derived from the service's tracked files and the shared Docker context configuration and Maven parent POM. Adding a service to the Maven aggregator's module list leaves the existing image tags stable. ECR images with matching tags are reused. The first run with these tags may build every service, and changes to shared dependencies can trigger several builds. When adding a shared Docker build input, include it in the workflow's fingerprint.
- The workflow applies the QA Terraform root, publishes the web app, and verifies every backend ALB target group. Once QA is healthy, GitHub-hosted jobs build the Android debug APK and unsigned Windows installer with the current HTTPS API Gateway endpoint. A final job manages both S3 objects in the Terraform state at `foraf-date/qa/downloads.tfstate` and verifies the public HTTPS download URLs.
