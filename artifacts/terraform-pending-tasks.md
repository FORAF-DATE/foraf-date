# Terraform pending tasks

## Completed for QA

- [x] Verify the existing QA patient-registration path, profile persistence, welcome webhook, and n8n workflow.

## Pending QA administration

- [ ] Configure bastion-based access to the EC2 services and n8n, with SSH restricted to an approved client IP. Provide database access through an SSH tunnel to private PostgreSQL; do not expose SSH or database ports publicly.

## Pending before public release

- [x] **Deploy the QA static frontend to S3.** Publish the web app, debug APK, and unsigned Windows installer in the public `foraf-date-qa` S3 website bucket. The endpoint is HTTP-only and no CloudFront distribution is deployed.
- [ ] **Reconnect the API.** The backend and ALB were destroyed. Deploy them again and provide a secure API path; S3 website hosting does not proxy API requests, and patient-profile requests currently assume same-origin `/api/patients`.
- [ ] **Add HTTPS for public release.** S3 website endpoints only support HTTP. Select an HTTPS delivery layer and domain before enabling PWA/service-worker use or collecting real credentials.
- [ ] **Prepare release clients.** Sign the Android APK/AAB and Windows installer, then publish versioned release artifacts. Current APK is a debug build and the Windows installer is unsigned.

## Pending before team or production use

- [ ] **Move Terraform state to a shared backend.** Use an encrypted, versioned S3 state bucket with state locking, migrate the current local state, and document recovery.
- [ ] **Add CI/CD identity and deployment roles.** Use GitHub Actions OIDC with least-privilege policies for ECR builds, Terraform plans, and reviewed deployments; replace Learner Lab instance profiles for non-QA environments.
- [ ] **Add observability and cost controls.** Configure CloudWatch log groups and retention, service/RDS/ALB alarms, and AWS Budgets notifications.
- [ ] **Harden database operations.** Keep encryption and the current 7-day QA backups; for production decide Multi-AZ, deletion protection, longer backup retention, final snapshots, and restore testing. QA currently skips final snapshots and is single-AZ.
- [ ] **Remove plaintext secret input from local Terraform variables.** Keep credentials out of Git and plans; provision or rotate Gmail credentials through an approved secret-injection process instead of relying on the local plaintext `backend.auto.tfvars`.
