# Terraform for FORAF-DATE

The QA environment is defined in `environments/qa/`. It creates a VPC in `us-east-1`, two isolated database subnets, two private application subnets, two public subnets, and two private RDS PostgreSQL `16.16` instances for `ms_auth` and `ms_patients`. Each database accepts TCP port `5432` from its corresponding application's security group. RDS manages the master passwords in AWS Secrets Manager.

The application subnets are named `foraf-date-qa-private-app-subnet-1` and `foraf-date-qa-private-app-subnet-2`. Their route table has no internet route. Terraform also creates two ECR repositories. After the images are published, you can enable two private EC2 instances with VPC endpoints for ECR, Secrets Manager, and S3, plus an internet-facing Application Load Balancer and a WAF in the public subnets.

The load balancer listens on HTTP port `80` and routes by path: `/api/patients*` to `ms-patients` on `8081` and `/api/auth*` to `ms-auth` on `8080`. Any other path returns `404`. This matches the same-origin `/api/auth` and `/api/patients` paths used by the web client, so CORS stays disabled unless the SPA is served from a different origin.

## Static frontend and downloads

`environments/frontend/` configures S3 static website hosting only; it creates no CloudFront distribution, EC2, RDS, VPC, or ALB. The QA website is currently deployed in bucket `foraf-date-qa` at `http://foraf-date-qa.s3-website-us-east-1.amazonaws.com`. 

### Available QA Platforms:

- **Web Application:** [http://foraf-date-qa.s3-website-us-east-1.amazonaws.com](http://foraf-date-qa.s3-website-us-east-1.amazonaws.com)
- **Android APK:** [http://foraf-date-qa.s3-website-us-east-1.amazonaws.com/downloads/android/app.apk](http://foraf-date-qa.s3-website-us-east-1.amazonaws.com/downloads/android/app.apk)
- **Desktop Installer:** [http://foraf-date-qa.s3-website-us-east-1.amazonaws.com/downloads/desktop/installer.exe](http://foraf-date-qa.s3-website-us-east-1.amazonaws.com/downloads/desktop/installer.exe)

The site and download objects are publicly readable. S3 website endpoints use HTTP only, so they are suitable for a temporary visual QA preview, not production or PWA service-worker installation. Do not upload secrets or private files to this bucket.

The API backend is not part of this environment, and S3 does not proxy API requests. The current QA ALB and backend were destroyed, so authentication and patient API calls will not work until an HTTPS API is deployed separately and the clients are configured to reach it. The web client also needs a same-origin API proxy or configurable patient-profile API base before using a separate API origin.

The bucket itself is not managed by Terraform: this account's service control policy denies the S3 object-lock read required by the AWS provider's `aws_s3_bucket` resource. The bucket was created separately and remains outside Terraform state; Terraform manages its website configuration, encryption, ownership controls, public-access settings, and read policy. If the bucket is ever absent, create it first (only once) with the AWS CLI:

```powershell
aws s3api create-bucket --bucket foraf-date-qa --region us-east-1
```

From the repository root, initialize and review the S3 configuration before applying it:

```powershell
terraform -chdir=terraform/environments/frontend init
terraform -chdir=terraform/environments/frontend validate
terraform -chdir=terraform/environments/frontend plan
# Run only after reviewing the plan; this configures public website access.
terraform -chdir=terraform/environments/frontend apply
```

Review the plan before applying. It configures the existing bucket; it does not create or delete the bucket itself. `terraform destroy` also leaves the bucket and its contents behind. S3 storage, requests, and public data transfer can incur charges. The bucket name defaults to `foraf-date-qa`; override `site_bucket_name` if that globally unique name is unavailable.

After the environment is applied, the web build and upload run locally. Install web dependencies once, then publish the SPA and optionally upload previously built installers:

```powershell
npm --prefix .\clients\web ci
.\terraform\scripts\publish-frontend.ps1
.\terraform\scripts\publish-frontend.ps1 `
    -AndroidApkPath .\clients\android\app\build\outputs\apk\debug\app-debug.apk `
    -DesktopInstallerPath .\clients\desktop\release\FORAF-DATE-Desktop-Setup-0.1.0-x64.exe
```

`publish-frontend.ps1` builds the SPA on this computer, syncs `clients/web/dist/` to S3, uploads optional APK/EXE paths under `/downloads/`, and prints their public S3 website URLs. It does not apply Terraform or build the APK/EXE. There is no CDN cache to invalidate. Use a signed release APK for distribution; the current `app-debug.apk` is for QA. The Windows installer is unsigned.

Build the Android APK with web assets bundled locally using the instructions in the repository [README](../README.md#build-client-applications-locally), then upload it with the publish script. To create a QR code that downloads the uploaded APK:

```powershell
$apkUrl = (terraform -chdir=terraform/environments/frontend output -raw android_download_url_prefix) + "app.apk"
.\start-mobile.ps1 -ApkUrl $apkUrl -NoOpen
```

The website's `index.html` is configured as the S3 error document for client-side routes; S3 may return an HTTP `404` status for a route while serving that page. Direct S3 website URLs use HTTP, and there is no API path routing.

## Directory structure

```text
terraform/
|-- environments/
|   |-- frontend/          # Public S3 website for the static SPA and downloads
|   `-- qa/
|       |-- backend.tf       # ECR repositories, optional EC2 deployment, and ALB ingress
|       |-- main.tf          # QA configuration and module calls
|       |-- moved.tf         # Migrates resource addresses from the previous layout
|       |-- outputs.tf       # VPC ID, RDS details, instance IDs, and API URL
|       |-- providers.tf     # AWS provider and allowed account
|       `-- variables.tf     # Region, account, instance class, and PostgreSQL version
|-- modules/
|   |-- backend/            # Private EC2, VPC endpoints, and secrets
|   |-- database/           # RDS, DB subnet group, and security groups
|   |-- ingress/            # Public ALB, target groups, path routing, and WAF
|   |-- n8n/                # Optional public-subnet EC2 host with private-only webhook access
|   `-- network/            # VPC, isolated and public subnets, and route tables
`-- scripts/
    |-- images.sh           # Builds and pushes both backend images to ECR
    |-- publish-frontend.ps1 # Builds the SPA locally and uploads site/download files to S3
    |-- start.sh            # Initializes Terraform, generates a plan, and offers to apply it
    `-- destroy.sh          # Initializes Terraform and shows the destruction plan
```

Each module separates its resources into Terraform files by concern. If you applied the previous configuration, keep the existing state in `environments/qa/` and generate a new plan. The `moved` blocks map resources in state to their new module addresses. Verify that the plan shows no replacements from the directory changes.

Each Terraform-managed resource that supports tags has a descriptive `Name` starting with `foraf-date-qa`. The subnets are named `foraf-date-qa-private-db-subnet-1` and `foraf-date-qa-private-db-subnet-2`. The route table, RDS subnet group, and security groups have names that describe their roles. Subnet-to-route-table associations are identified by the IDs of the resources they connect.

## Run the scripts

On Windows, open Git Bash and run the script you need from the repository root. Both scripts switch to `environments/qa/`, select the `default` profile, and check AWS access in `us-east-1`.

```bash
bash terraform/scripts/start.sh
```

`start.sh` runs `terraform init`, `terraform validate`, and `terraform plan`. Review the plan and type `yes` to apply it. The script displays the QA outputs after the apply succeeds.

Before generating or applying the plan, `start.sh` looks for a VPC named `foraf-date-qa` in `us-east-1`. If it finds one, the script proceeds only if the VPC ID is recorded in the QA state. The script stops if multiple VPCs match or AWS rejects the lookup. Use this script to enable the check and use shared state before deploying from another machine or from CI.

```bash
bash terraform/scripts/destroy.sh
```

`destroy.sh` runs `terraform init` and `terraform destroy`. Terraform shows which resources it will delete and asks for confirmation.

From PowerShell, call Git Bash directly if `bash` opens WSL. Run the command for the operation you want.

```powershell
& 'C:\Program Files\Git\bin\bash.exe' 'terraform/scripts/start.sh'
& 'C:\Program Files\Git\bin\bash.exe' 'terraform/scripts/destroy.sh'
```

If your AWS Academy session has expired, select **Start Lab** in the same Learner Lab. Open **AWS Details → AWS CLI** and update the three temporary credential values in the `[default]` section of `%USERPROFILE%\.aws\credentials`. Save the file and rerun the script.

The following sections show the equivalent manual commands in PowerShell.

## 1. Set up PowerShell

Change to the QA environment directory. Use your configured AWS CLI profile and verify that the account is `590183758160`.

```powershell
Set-Location 'C:\Users\javie\Downloads\foraf-date\terraform\environments\qa'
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

With empty state and backend compute disabled, the first plan should show `31 to add, 0 to change, 0 to destroy`. Verify that it includes a new VPC, four subnets, two ECR repositories, and two RDS instances with `publicly_accessible = false`. If QA already contains the original VPC and RDS resources in Terraform state, verify that the plan adds the missing resources without replacing the existing ones. If the plan matches, apply the saved plan.

```powershell
terraform apply "qa.tfplan"
```

This step creates AWS resources and may incur charges. Terraform does not create IAM roles; EC2 instances use the existing `LabInstanceProfile`. When it finishes, view the VPC ID and the RDS endpoints.

```powershell
terraform output
```

## 3. Publish images and deploy the backend and ingress

Apply the first plan so the ECR repositories exist. With Docker running, build and push both images from the repository root. The script requires Git Bash and the AWS CLI.

```bash
bash terraform/scripts/images.sh qa-v1 --write-tfvars
```

The tag is required and must be new for every build because the repositories use immutable tags. `--write-tfvars` writes `terraform/environments/qa/backend.auto.tfvars` with both services, which enables the EC2 instances and the ALB. Without it, the images are pushed but the backend and ingress modules stay disabled.

Review and apply the backend plan:

```bash
terraform -chdir=terraform/environments/qa plan -out=backend.tfplan
terraform -chdir=terraform/environments/qa apply backend.tfplan
```

The plan should add one EC2 instance per service in the existing private application subnets, the private VPC endpoints, the shared secret, the public subnets, the internet gateway, the ALB with two target groups, and the WAF. Instances use the existing `LabInstanceProfile`; Terraform does not create IAM roles. If the Learner Lab identity cannot create the internet gateway, load balancer, or WAF, Terraform stops; there is no partial fallback.

### Optional n8n welcome-email integration

n8n is disabled by default. To enable it, first configure `backend_image_tags` as above, then add these values to the ignored `environments/qa/backend.auto.tfvars` file. Keep the Gmail app password private; do not commit or share the file.

```hcl
n8n_enabled            = true
n8n_gmail_sender_email = "your-sender@gmail.com"
n8n_gmail_app_password = "your-gmail-app-password"
```

The plan adds a `t3.micro` EC2 instance with a public IPv4 address in a public subnet, so it can pull the n8n image and send mail through Gmail SMTP on port `465`. Its security group has **no internet-facing ingress**: TCP `5678` is accepted only from `ms-patients`, and egress is limited to HTTPS `443` and SMTP `465`. The n8n editor is not exposed publicly. Terraform uses the existing `LabInstanceProfile`, which must permit `secretsmanager:GetSecretValue` for the n8n runtime secret.

The Gmail app password and a generated webhook token are written to Secrets Manager using Terraform's write-only secret-version argument; they are not stored in Terraform state. The local tfvars file still contains the Gmail app password, so protect it and retain it for future plans. Increment `n8n_credentials_version` when rotating the Gmail app password; doing so also rotates the webhook token and replaces the QA backend and n8n instances so they reload the matching values. The n8n workflow and credentials are imported again at startup, but its local execution history is lost when that instance is replaced. Leave `n8n_enabled = false` to avoid creating the n8n instance and its secret. The EC2 instance, public IPv4 address, EBS storage, Secrets Manager secret, and outbound data can incur charges. The integration is optional; when enabled in `backend.auto.tfvars`, Terraform creates these resources after you review and apply the plan.

View the public API address and the instance IDs:

```bash
terraform -chdir=terraform/environments/qa output api_base_url
terraform -chdir=terraform/environments/qa output backend_instances
```

Wait for both target groups to report healthy, replacing each ARN from the output:

```bash
terraform -chdir=terraform/environments/qa output -json backend_target_groups
aws elbv2 describe-target-health --region us-east-1 --target-group-arn TARGET_GROUP_ARN \
    --query "TargetHealthDescriptions[].TargetHealth.State" --output text
```

Then confirm that the load balancer reaches each service. Without a token both calls return `401`, which proves the path rules and the services respond; any other status means the route or the backend is unhealthy. The ALB health checks call `/actuator/health` directly on each target port, so that path is not exposed through the public listener.

```bash
curl -i "$(terraform -chdir=terraform/environments/qa output -raw api_base_url)/api/auth/patients/me"
curl -i "$(terraform -chdir=terraform/environments/qa output -raw api_base_url)/api/patients/me"
```

To update one service, build and push just its image with a new tag, then change only that service's entry in `backend.auto.tfvars`. For example, set `ms-auth` to `qa-v2` and keep `ms-patients` at `qa-v1`. Generate a new plan and review any proposed replacements. Existing instances keep their AMI during routine deployments, so a new Amazon Linux release does not trigger an unrelated replacement. Keep both keys in the map. The previous `backend_image_tag` setting still works as a shared default when `backend_image_tags` is absent.

Use the ID of each instance in the following command. Cloud-init reports when the local Spring health endpoint responds. Check again after startup if it is still running.

```powershell
aws ec2 get-console-output --region us-east-1 --instance-id INSTANCE_ID --latest --query Output --output text
```

Each instance pulls its image by digest and reads its RDS master's credentials and the shared service key at startup. For this QA test, the containers use the RDS master accounts for Flyway. Relaunch the containers with fresh credentials after RDS rotates them. Backend instances use the existing `LabInstanceProfile` (backed by `LabRole`); Terraform does not create IAM roles. The Learner Lab identity still needs permission to create VPC endpoints, the internet gateway, load balancer, and WAF. The interface endpoints, EC2 instances, ALB, and WAF can incur charges. Keep `backend.auto.tfvars` alongside the QA state for future plans, but remove it before running `start.sh` from scratch on empty state.

## 4. Delete the test resources

Run these commands from the same directory with the same AWS profile and Terraform state.

```powershell
terraform init
terraform state list
terraform destroy
```

Review the resources in state and the destruction plan. If the plan matches the QA resources you want to remove, type `yes` when Terraform asks for confirmation. Run `terraform state list` again after Terraform finishes. An empty list confirms that the state no longer contains any managed resources.

QA sets `skip_final_snapshot = true`, so destroying RDS does not create final snapshots and the next create-and-destroy cycle cannot fail with `DBSnapshotAlreadyExists`. Set `-var="skip_final_snapshot=false"` only if you intentionally need final snapshots; in that case delete them before repeating the cycle.

Destroy also deletes the two QA ECR repositories and their images. After the state is empty, remove `backend.auto.tfvars` before running `start.sh` again, because Terraform auto-loads it and the backend module would try to find images that no longer exist. The file is already ignored by Git.

## Local state and GitHub Actions

Keep `terraform.tfstate` to manage or delete resources from this test. The root `.gitignore` excludes local state, saved plans, `.tfvars` files, and the generated `.terraform/` directory. Commit `environments/qa/.terraform.lock.hcl` so everyone uses the same AWS provider version.

Before deploying from GitHub Actions, configure a shared remote backend with locking. If you already created resources locally, migrate the existing state to that backend.
