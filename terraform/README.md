# Terraform for foraf-date-qa

The QA environment is defined in `environments/qa/`. It creates a VPC in `us-east-1`, two isolated database subnets, two private application subnets, and two private RDS PostgreSQL `16.16` instances for `ms_auth` and `ms_patients`. Each database accepts TCP port `5432` from its corresponding application's security group. RDS manages the master passwords in AWS Secrets Manager.

The application subnets are named `foraf-date-qa-private-app-subnet-1` and `foraf-date-qa-private-app-subnet-2`. Their route table has no internet route. Terraform also creates two ECR repositories. After the images are published, you can enable two private EC2 instances with VPC endpoints for ECR, Secrets Manager, and S3.

## Directory structure

```text
terraform/
|-- environments/
|   `-- qa/
|       |-- backend.tf       # ECR repositories and optional EC2 deployment
|       |-- main.tf          # QA configuration and module calls
|       |-- moved.tf         # Migrates resource addresses from the previous layout
|       |-- outputs.tf       # VPC ID and RDS connection details
|       |-- providers.tf     # AWS provider and allowed account
|       `-- variables.tf     # Region, account, instance class, and PostgreSQL version
|-- modules/
|   |-- backend/            # Private EC2, VPC endpoints, and instance roles
|   |-- database/           # RDS, DB subnet group, and security groups
|   `-- network/            # VPC, isolated subnets, and route tables
`-- scripts/
    |-- start.sh            # Initializes Terraform, generates a plan, and offers to apply it
    `-- destroy.sh          # Initializes Terraform and shows the destruction plan
```

Each module contains `main.tf`, `variables.tf`, and `outputs.tf`. If you applied the previous configuration, keep the existing state in `environments/qa/` and generate a new plan. The `moved` blocks map resources in state to their new module addresses. Verify that the plan shows no replacements from the directory changes.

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

With empty state and backend compute disabled, the first plan should show `24 to add, 0 to change, 0 to destroy`. Verify that it includes a new VPC, four subnets, two ECR repositories, and two RDS instances with `publicly_accessible = false`. If QA already contains the original VPC and RDS resources in Terraform state, verify that the plan adds the missing resources without replacing the existing ones. If the plan matches, apply the saved plan.

```powershell
terraform apply "qa.tfplan"
```

This step creates AWS resources and may incur charges. Terraform checks the role's creation permissions during `apply`. When it finishes, view the VPC ID and the RDS endpoints.

```powershell
terraform output
```

## 3. Publish images and enable private EC2

Apply the first plan so the ECR repositories exist. From the repository root, use PowerShell with Docker running to build and push both images for the same tag. Stop if a command fails. For a new build, choose a new tag because these repositories use immutable tags.

```powershell
$env:AWS_PROFILE = 'default'
$qaRegistry = '590183758160.dkr.ecr.us-east-1.amazonaws.com'
$qaTag = 'qa-v1'
aws ecr get-login-password --region us-east-1 | docker login --username AWS --password-stdin $qaRegistry

$authImage = "$qaRegistry/foraf-date-qa-ms-auth:$qaTag"
$patientsImage = "$qaRegistry/foraf-date-qa-ms-patients:$qaTag"
docker build --platform linux/amd64 -f services/ms-auth/Dockerfile -t $authImage .
docker push $authImage
docker build --platform linux/amd64 -f services/ms-patients/Dockerfile -t $patientsImage .
docker push $patientsImage
```

Save the image tag in a local Terraform variables file so future plans keep compute enabled. After both pushes succeed, run these commands from the repository root:

```powershell
Set-Location terraform/environments/qa
@"
backend_image_tags = {
  ms-auth     = "$qaTag"
  ms-patients = "$qaTag"
}
"@ | Set-Content -Encoding ascii backend.auto.tfvars
terraform plan "-out=backend.tfplan"
```

Review the plan. It should add one EC2 instance per service in the existing private application subnets, the private VPC endpoints, and the roles and secret needed for startup. Apply and check the instance IDs:

```powershell
terraform apply "backend.tfplan"
terraform output backend_instances
```

To update one service, build and push just its image with a new tag, then change only that service's entry in `backend.auto.tfvars`. For example, set `ms-auth` to `qa-v2` and keep `ms-patients` at `qa-v1`. Generate a new plan and review any proposed replacements. Existing instances keep their AMI during routine deployments, so a new Amazon Linux release does not trigger an unrelated replacement. Keep both keys in the map. The previous `backend_image_tag` setting still works as a shared default when `backend_image_tags` is absent.

Use the ID of each instance in the following command. Cloud-init reports when the local Spring health endpoint responds. Check again after startup if it is still running.

```powershell
aws ec2 get-console-output --region us-east-1 --instance-id INSTANCE_ID --latest --query Output --output text
```

Each instance pulls its image by digest and reads its RDS master's credentials and the shared service key at startup. For this QA test, the containers use the RDS master accounts for Flyway. Relaunch the containers with fresh credentials after RDS rotates them. The Learner Lab role needs permission to create VPC endpoints, EC2 instance roles and profiles, and to pass those roles to EC2. The interface endpoints and EC2 instances can incur charges. Keep `backend.auto.tfvars` alongside the QA state for future plans.

## 4. Delete the test resources

Run these commands from the same directory with the same AWS profile and Terraform state.

```powershell
terraform init
terraform state list
terraform destroy
```

Review the resources in state and the destruction plan. If the plan matches the QA resources you want to remove, type `yes` when Terraform asks for confirmation. Run `terraform state list` again after Terraform finishes. An empty list confirms that the state no longer contains any managed resources.

RDS saves a final snapshot for each database before deleting it. Those snapshots remain in AWS and may incur charges. If you repeat the create and destroy cycle, a snapshot with the same final identifier can block the next `destroy`.

Destroy also deletes the two QA ECR repositories and their images.

## Local state and GitHub Actions

Keep `terraform.tfstate` to manage or delete resources from this test. The root `.gitignore` excludes local state, saved plans, `.tfvars` files, and the generated `.terraform/` directory. Commit `environments/qa/.terraform.lock.hcl` so everyone uses the same AWS provider version.

Before deploying from GitHub Actions, configure a shared remote backend with locking. If you already created resources locally, migrate the existing state to that backend.
