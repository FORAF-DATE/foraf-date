# Terraform pending tasks

## Completed for QA

- [x] Verify the existing QA patient-registration path, profile persistence, welcome webhook, and n8n workflow.

## Pending QA administration

- [ ] Configure bastion-based access to the EC2 services and n8n, with SSH restricted to an approved client IP. Provide database access through an SSH tunnel to private PostgreSQL; do not expose SSH or database ports publicly.

## Pending before public release

- [x] **Prepare static frontend delivery.** Add a standalone Terraform environment for a private S3 bucket and CloudFront SPA/download distribution, plus a local build-and-publish script. This is code only; it has not been applied and creates no resources yet.
- [ ] **Reconnect the API.** The backend and ALB were destroyed. Deploy them again and configure an API origin/path behavior before expecting login, registration, or patient operations to work from the static front.
- [ ] **Add a domain and TLS.** Configure the Route 53 records and ACM certificate, serve the public client over HTTPS, and redirect HTTP to HTTPS while preserving same-origin API routing.
- [ ] **Prepare release clients.** Sign the Android APK/AAB and Windows installer, publish versioned artifacts, and add or distribute their CloudFront download links. Current builds are local QA/debug or unsigned artifacts.

## Pending before team or production use

- [ ] **Move Terraform state to a shared backend.** Use an encrypted, versioned S3 state bucket with state locking, migrate the current local state, and document recovery.
- [ ] **Add CI/CD identity and deployment roles.** Use GitHub Actions OIDC with least-privilege policies for ECR builds, Terraform plans, and reviewed deployments; replace Learner Lab instance profiles for non-QA environments.
- [ ] **Add observability and cost controls.** Configure CloudWatch log groups and retention, service/RDS/ALB alarms, and AWS Budgets notifications.
- [ ] **Harden database operations.** Keep encryption and the current 7-day QA backups; for production decide Multi-AZ, deletion protection, longer backup retention, final snapshots, and restore testing. QA currently skips final snapshots and is single-AZ.
- [ ] **Remove plaintext secret input from local Terraform variables.** Keep credentials out of Git and plans; provision or rotate Gmail credentials through an approved secret-injection process instead of relying on the local plaintext `backend.auto.tfvars`.
