locals {
  repo_root = abspath("${path.root}/../../..")
}

module "frontend" {
  source = "../../modules/frontend"

  site_bucket_name = var.frontend_bucket_name
  aws_region       = var.aws_region

  upload_frontend = var.frontend_upload_enabled && local.backend_image_tags != null

  api_base_url          = try("http://${module.ingress[0].alb_dns_name}/api/auth", "")
  patients_api_base_url = try("http://${module.ingress[0].alb_dns_name}/api/patients", "")

  upload_android_apk       = true
  upload_desktop_installer = true
  android_apk_path         = "${local.repo_root}/clients/android/app/build/outputs/apk/debug/app-debug.apk"
  desktop_installer_path   = "${local.repo_root}/clients/desktop/release/FORAF-DATE-Desktop-Setup-0.1.0-x64.exe"
}
