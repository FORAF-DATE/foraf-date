# Terraform

Infrastructure as Code for FORAF-DATE. Each environment lives in its own folder and has its own modules.

| Environment | Folder | Guide |
|-------------|--------|-------|
| QA (AWS learner lab) | [`environments/qa`](environments/qa) | [Terraform for the QA environment](environments/qa/README.md) |

The scripts that deploy and destroy QA are in `environments/qa/scripts/`: `ci/` for the workflow and `local/` for you.
