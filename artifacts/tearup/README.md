# Levantamiento de QA con Terraform

Ejecuta los comandos desde la raíz de `foraf-date`. Este flujo sirve para un entorno nuevo o después de un [teardown completo](../teardown/README.md).

## 1. Preparar el entorno

- Activa **Start Lab** en AWS Academy. Si la sesión expiró, actualiza las tres credenciales temporales desde **AWS Details → AWS CLI** en la sección `[default]` de `%USERPROFILE%\.aws\credentials`.
- Usa Windows con Git Bash, PowerShell, AWS CLI y Terraform `>= 1.11.0, < 2.0.0`. Ten Docker en ejecución con Buildx. Para los clientes, instala Node.js/npm, JDK 21 y Android SDK 36.
- Si QA ya existe, conserva el estado de `terraform/environments/qa`. Si el script detecta una VPC QA fuera del estado, recupera el estado correspondiente antes de continuar.

En **Git Bash**, comprueba que la cuenta sea `590183758160`:

```bash
export AWS_PROFILE=default
export AWS_REGION=us-east-1
aws sts get-caller-identity --region us-east-1
```

## 2. Crear la infraestructura base

```bash
bash terraform/scripts/start.sh
```

Con estado vacío, el script inicializa y valida Terraform y planea la VPC, las subredes, las dos RDS PostgreSQL privadas, los dos repositorios ECR y el sitio S3. Para este arranque, omite los tags de backend guardados en `backend.auto.tfvars` y desactiva n8n. Revisa el plan y escribe `yes`. Al finalizar, comprueba las salidas `backend_repository_urls` y `frontend_site_url`.

## 3. Publicar las imágenes en ECR

En **Git Bash**:

```bash
bash terraform/scripts/images.sh ms-auth qa-v1 --write-tfvars
bash terraform/scripts/images.sh ms-patients qa-v2 --write-tfvars
```

Los tags son ejemplos. ECR usa tags inmutables, así que elige uno libre para cada compilación. Cada comando publica una imagen `linux/amd64` y actualiza su entrada en `terraform/environments/qa/backend.auto.tfvars`. Verifica que `backend_image_tags` tenga ambas claves con los tags publicados.

## 4. Desplegar el backend

En `terraform/environments/qa/backend.auto.tfvars`, conserva el mapa de imágenes y agrega o actualiza `frontend_upload_enabled = false`. Así puedes crear el ALB y obtener su URL antes de compilar el APK y el instalador.

Agrega el origen que devuelve `terraform -chdir=terraform/environments/qa output -raw frontend_site_url` a `auth_cors_allowed_origins` y `patients_cors_allowed_origins`. Conserva los orígenes que ya usan los clientes. Este ejemplo corresponde a la configuración de QA del bucket predeterminado:

```hcl
auth_cors_allowed_origins = [
  "http://foraf-date-qa.s3-website-us-east-1.amazonaws.com",
  "https://localhost",
  "http://localhost",
  "null",
]

patients_cors_allowed_origins = [
  "http://foraf-date-qa.s3-website-us-east-1.amazonaws.com",
  "https://localhost",
  "http://localhost",
  "null",
]
```

Para QA sin correo, usa `n8n_enabled = false`. Para activar el correo de bienvenida, usa `n8n_enabled = true` y configura `n8n_gmail_sender_email` y `n8n_gmail_app_password` con una contraseña de aplicación de Gmail. Mantén el archivo local, fuera de Git. Las EC2 usan el perfil existente `LabInstanceProfile`. [Configuración de Terraform y n8n](../../terraform/README.md).

En **Git Bash**, revisa y confirma el plan para crear las EC2 privadas del backend, los endpoints de VPC, el ALB y el WAF:

```bash
bash terraform/scripts/start.sh
terraform -chdir=terraform/environments/qa output -raw api_base_url
```

### Cuentas de prueba para escritorio

El cliente de escritorio inicia sesión con cuentas de personal. El seed del `.env` local crea usuarios en la base de desarrollo. Para crearlos en QA, configura un secreto JSON llamado `foraf-date-qa/staff-seed` en AWS Secrets Manager (`us-east-1`) con contraseñas de prueba nuevas y distintas para estas tres claves:

| Usuario | Rol | Clave en Secrets Manager |
| --- | --- | --- |
| `admin.test` | Administrador | `AUTH_SEED_ADMIN_PASSWORD` |
| `receptionist.test` | Recepción | `AUTH_SEED_RECEPTIONIST_PASSWORD` |
| `ophthalmologist.test` | Oftalmólogo | `AUTH_SEED_OPHTHALMOLOGIST_PASSWORD` |

Guarda el ARN completo del secreto en `terraform/environments/qa/staff-seed.auto.tfvars`. El archivo local está excluido de Git y solo necesita el ARN:

```hcl
auth_staff_seed_secret_arn = "<ARN completo del secreto>"
```

`LabInstanceProfile` debe poder leer el secreto con `secretsmanager:GetSecretValue`. Si todavía vas a lanzar el backend, puedes preparar el secreto y el archivo antes del segundo `start.sh`. Cuando arranque `ms-auth`, leerá el secreto y creará o actualizará las tres cuentas en RDS de QA.

Si el backend ya está desplegado, revisa el plan antes de aplicar. Activar el seed reemplaza la EC2 de `ms-auth` y su registro en el ALB. El login de escritorio y móvil se interrumpe durante el reemplazo. Para desplegar únicamente ese cambio, usa el [plan acotado del README de Terraform](../../terraform/README.md#optional-qa-staff-accounts).

## 5. Compilar y publicar el frontend

En **PowerShell**, configura los clientes con la URL del ALB. Si el ALB se vuelve a crear y cambia el DNS, recompila ambos binarios antes de publicar.

```powershell
$env:AWS_PROFILE = 'default'
$qa = 'terraform/environments/qa'
$api = terraform -chdir=$qa output -raw api_base_url
if ($LASTEXITCODE -ne 0 -or -not $api) { throw 'Falta la URL del ALB de QA.' }
$env:VITE_API_BASE_URL = "$api/api/auth"
$env:VITE_PATIENTS_API_BASE_URL = "$api/api/patients"
Remove-Item Env:CAPACITOR_SERVER_URL -ErrorAction SilentlyContinue

foreach ($client in 'web', 'android', 'desktop') {
    npm --prefix "./clients/$client" ci
    if ($LASTEXITCODE -ne 0) { throw "Falló npm ci para $client." }
}

Push-Location .\clients\android
try {
    npm run cap:sync
    if ($LASTEXITCODE -ne 0) { throw 'Falló la sincronización de Capacitor.' }
    .\gradlew.bat assembleDebug
    if ($LASTEXITCODE -ne 0) { throw 'Falló la compilación del APK.' }
} finally {
    Pop-Location
}

npm --prefix .\clients\desktop run build:installer
if ($LASTEXITCODE -ne 0) { throw 'Falló la compilación del instalador.' }
```

Cambia `frontend_upload_enabled` a `true` en `backend.auto.tfvars`. El script verifica que existan los binarios y solicita confirmación. Durante el apply, Terraform compila y sube la SPA, el APK de depuración y el instalador de Windows sin firmar.

```powershell
.\terraform\scripts\publish-frontend.ps1
```

## 6. Verificar QA

En **PowerShell**:

```powershell
$env:AWS_PROFILE = 'default'
$qa = 'terraform/environments/qa'
$targets = terraform -chdir=$qa output -json backend_target_groups | ConvertFrom-Json
foreach ($target in $targets.PSObject.Properties) {
    Write-Output $target.Name
    aws elbv2 describe-target-health --region us-east-1 --target-group-arn $target.Value --query 'TargetHealthDescriptions[].TargetHealth.State' --output text
}

$api = terraform -chdir=$qa output -raw api_base_url
curl.exe -i "$api/api/auth/patients/me"
curl.exe -i "$api/api/patients/me"

terraform -chdir=$qa output -raw frontend_site_url
terraform -chdir=$qa output -raw frontend_android_download_url
terraform -chdir=$qa output -raw frontend_desktop_download_url
```

Espera a que ambos grupos reporten `healthy`. Las dos peticiones sin token deben devolver `401`. Abre el sitio y comprueba que ambos enlaces entreguen sus archivos. El sitio y la API de QA usan HTTP. Usa datos de prueba.

Si habilitaste las cuentas de personal, prueba el login de escritorio con `receptionist.test` y su contraseña de Secrets Manager. Para verificar los tres roles desde la API, usa `POST /api/auth/staff/login` y comprueba que cada respuesta sea `200`, con el usuario y rol esperados. Con el encabezado `Origin: null`, la respuesta debe incluir `Access-Control-Allow-Origin: null` para el cliente Electron empaquetado. Evita imprimir el token o la contraseña en la salida de la prueba.

Si un destino queda en `unhealthy`, consulta el ID de la EC2 con `terraform -chdir=terraform/environments/qa output -json backend_instances` y revisa su arranque con `aws ec2 get-console-output --region us-east-1 --instance-id ID --latest --query Output --output text`.

Al terminar el uso de QA, sigue el [procedimiento de teardown](../teardown/README.md) para eliminar los recursos.
