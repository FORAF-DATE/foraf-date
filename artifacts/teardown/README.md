# Teardown QA - FORAF-DATE

Procedimiento para eliminar **toda** la infraestructura de FORAF-DATE QA en AWS,
incluidos el bucket S3 y los secretos creados fuera de Terraform.

- **Cuenta AWS:** `590183758160`
- **Perfil:** `default`
- **Region:** `us-east-1`
- **Directorio de trabajo:** raíz del repositorio (`foraf-date`)
- **Irreversible:** se pierden los datos de RDS y las imagenes de ECR.

## Alcance

| Recurso | Origen | Como se elimina |
| --- | --- | --- |
| VPC, subnets, route tables, IGW, SGs, 4 VPC endpoints | Terraform (`environments/qa`) | `terraform destroy` |
| EC2 `ms-auth`, `ms-patients`, `n8n` + volumenes EBS | Terraform | `terraform destroy` |
| RDS `foraf-date-qa-ms-auth`, `foraf-date-qa-ms-patients` | Terraform | `terraform destroy` (sin snapshot final y elimina backups automaticos) |
| ECR `foraf-date-qa-ms-auth`, `foraf-date-qa-ms-patients` (imagenes `qa-v1`/`qa-v2`) | Terraform | `terraform destroy` (`force_delete = true`) |
| ALB, target groups, listeners, WAF `foraf-date-qa-alb-waf` | Terraform | `terraform destroy` |
| Secrets `foraf-date-qa/backend-patients-auth-key`, `foraf-date-qa/n8n/runtime` | Terraform | `terraform destroy` |
| Bucket S3 `foraf-date-qa` (SPA y `downloads/`) | Terraform (`modules/frontend`) | `terraform destroy` (lo vacia y elimina) |

No se toca `LabInstanceProfile`/IAM (no lo gestiona Terraform).

## Requisitos

1. Sesion de AWS Academy activa (si expiro: **Start Lab** y refrescar las credenciales
   del `[default]` en `%USERPROFILE%\.aws\credentials`).
2. `terraform` inicializado en `terraform/environments/qa`.
3. AWS CLI y perfil `default`.

## Paso 0 - Preflight

```powershell
$env:AWS_PROFILE = 'default'
aws sts get-caller-identity --region us-east-1
(terraform -chdir=terraform/environments/qa state list | Measure-Object -Line).Lines
```

Confirma que la cuenta sea `590183758160` y revisa que el estado corresponda a QA.
El número de entradas del estado puede incluir fuentes de datos y variar entre despliegues.

## Paso 1 - Destroy de Terraform QA

Conserva `backend.auto.tfvars` y, si existe, `staff-seed.auto.tfvars` durante el
destroy para que Terraform cargue la configuración con la que se desplegó QA.

```powershell
$env:AWS_PROFILE = 'default'
terraform -chdir=terraform/environments/qa plan -destroy "-out=qa-destroy.tfplan"
# Revisar el resumen: debe destruir los recursos del stack QA.
terraform -chdir=terraform/environments/qa apply "qa-destroy.tfplan"
Remove-Item -LiteralPath 'terraform\environments\qa\qa-destroy.tfplan' -Force
```

> Nota: en PowerShell el argumento `-out` debe ir entre comillas (`"-out=..."`).

Verificar que el estado quedo vacio:

```powershell
terraform -chdir=terraform/environments/qa state list
```

## Paso 2 - Verificar backups automaticos de RDS

QA usa `delete_automated_backups = true`. Repite las consultas hasta que desaparezcan
los snapshots automáticos de las instancias eliminadas:

```powershell
aws rds describe-db-snapshots --region us-east-1 `
  --query "DBSnapshots[?starts_with(DBInstanceIdentifier,'foraf-date')].[DBSnapshotIdentifier,SnapshotType,Status]"

aws rds describe-db-instance-automated-backups --region us-east-1 `
  --query "DBInstanceAutomatedBackups[?starts_with(DBInstanceIdentifier,'foraf-date')].[DBInstanceIdentifier,DbiResourceId,Status]"
```

Si aparece un backup con estado `retained`, usa su `DbiResourceId` en
`aws rds delete-db-instance-automated-backup --region us-east-1 --dbi-resource-id <id>`.
Si el listado de backups está vacío pero aún aparecen snapshots de tipo `automated`,
espera y vuelve a consultar. La API rechazó el borrado directo de esos snapshots
durante el teardown del 2026-12-03 y luego RDS los retiró automáticamente.

## Paso 3 - Verificar el bucket S3

El modulo `modules/frontend` vacia y elimina `foraf-date-qa` durante
`terraform destroy`. Solo si el bucket quedara por algun fallo, ejecutar el borrado
manual de respaldo:

```powershell
aws s3 rm s3://foraf-date-qa/ --recursive --region us-east-1
aws s3api delete-bucket --bucket foraf-date-qa --region us-east-1
```

Esto elimina objetos, website config, policy, encryption y public access block.
El nombre global queda libre e irreversiblemente liberado.

## Paso 4 - Eliminar secretos externos

Terraform elimina los secretos que administra. Para los secretos externos de
escritorio y Gmail, consulta el inventario y ejecuta solo los comandos de borrado
correspondientes a los nombres que aparezcan. La opción `--force-delete-without-recovery`
solicita el borrado definitivo.

```powershell
aws secretsmanager list-secrets --region us-east-1 --include-planned-deletion --query "SecretList[?starts_with(Name,'foraf-date')].[Name,DeletedDate]"
aws secretsmanager delete-secret --region us-east-1 --secret-id foraf-date-qa/staff-seed --force-delete-without-recovery
aws secretsmanager delete-secret --region us-east-1 --secret-id foraf-date/qa/gmail-smtp --force-delete-without-recovery
```

Repite el listado hasta que quede vacío. Retira la referencia local al ARN del
secreto de personal. Si `staff-seed.auto.tfvars` solo contiene esa referencia,
puedes eliminar el archivo.

## Paso 5 - Verificación final

```powershell
$env:AWS_PROFILE = 'default'
terraform -chdir=terraform/environments/qa state list

aws ec2 describe-instances --region us-east-1 `
  --filters "Name=tag:Project,Values=foraf-date" `
  --query "Reservations[].Instances[?State.Name!='terminated'].InstanceId"

aws ec2 describe-volumes --region us-east-1 `
  --filters "Name=tag:Project,Values=foraf-date" `
  --query "Volumes[].VolumeId"

aws rds describe-db-instances --region us-east-1 `
  --query "DBInstances[?starts_with(DBInstanceIdentifier,'foraf-date')].DBInstanceIdentifier"

aws rds describe-db-snapshots --region us-east-1 `
  --query "DBSnapshots[?starts_with(DBInstanceIdentifier,'foraf-date')].DBSnapshotIdentifier"

aws rds describe-db-instance-automated-backups --region us-east-1 `
  --query "DBInstanceAutomatedBackups[?starts_with(DBInstanceIdentifier,'foraf-date')].DBInstanceIdentifier"

aws ecr describe-repositories --region us-east-1 `
  --query "repositories[?starts_with(repositoryName,'foraf-date')].repositoryName"

aws elbv2 describe-load-balancers --region us-east-1 `
  --query "LoadBalancers[?starts_with(LoadBalancerName,'foraf-date')].LoadBalancerName"

aws wafv2 list-web-acls --region us-east-1 --scope REGIONAL `
  --query "WebACLs[?contains(Name,'foraf-date')].Name"

aws s3api list-buckets --query "Buckets[?Name=='foraf-date-qa'].Name"

aws ec2 describe-vpcs --region us-east-1 --filters 'Name=tag:Name,Values=foraf-date-qa' --query 'Vpcs[].VpcId'
aws ec2 describe-vpc-endpoints --region us-east-1 --filters 'Name=tag:Project,Values=foraf-date' --query 'VpcEndpoints[].VpcEndpointId'
aws ec2 describe-snapshots --region us-east-1 --owner-ids self --filters 'Name=tag:Name,Values=foraf-date*' --query 'Snapshots[].SnapshotId'
aws secretsmanager list-secrets --region us-east-1 --include-planned-deletion --query "SecretList[?starts_with(Name,'foraf-date')].[Name,DeletedDate]"
```

Resultado esperado: todas las consultas vacias.

## Paso 6 - Limpieza local (opcional)

- `terraform/environments/qa/backend.auto.tfvars` contiene la contrasena de Gmail y
  la configuracion de CORS/n8n. Borrarlo si no se va a redeployar (esta en `.gitignore`).
- Borrar planes guardados `terraform/environments/qa/*.tfplan` y
  `terraform/environments/qa/terraform.tfstate.backup` (pueden contener valores
  sensibles).

## Para volver a desplegar despues del teardown

Sigue la [guía de levantamiento](../tearup/README.md). El arranque con estado
vacío omite los tags anteriores. Tras recrear ECR, publica ambas imágenes y, si vas
a probar escritorio, crea un secreto de personal nuevo antes de desplegar el backend.

## Resultado de la ejecución del 2026-12-03

- El plan destruyó **80 recursos**, sin creaciones ni cambios. Se verificó que el estado de Terraform quedara vacío.
- Se comprobó que no quedaran EC2, volúmenes ni snapshots EBS, RDS, ECR, ALB, WAF, VPC, endpoints ni el bucket S3.
- Los dos snapshots automáticos de RDS desaparecieron al repetir las consultas. El inventario final quedó sin snapshots ni backups retenidos.
- Se eliminaron los secretos externos de personal y Gmail. El listado de Secrets Manager quedó vacío para FORAF-DATE, incluso con la opción que incluye borrados programados.
- Se retiraron la referencia local al secreto de personal y el plan guardado del teardown.

## Resultado de la ejecucion anterior (2026-12-02)

- `terraform destroy`: **73 recursos destruidos**, estado de Terraform vacio.
- Verificado sin recursos: EC2, volumenes EBS, RDS, ECR, ALB, WAF, VPC,
  VPC endpoints, Secrets Manager.
- Bucket S3 `foraf-date-qa`: vaciado y **eliminado** (en ese momento era manual).
- Limpieza local: borrados `qa-backend.tfplan`, `qa-bootstrap.tfplan` y
  `terraform.tfstate.backup`.
- El snapshot huerfano `rds:foraf-date-qa-2026-12-01-10-14` (20 GB) resulto ser un
  **backup automatico retenido** (`Status: retained`), no un snapshot normal. Se
  elimino con `aws rds delete-db-instance-automated-backup --dbi-resource-id
  db-ZSCPZWZOKPIZGA7WQQVRK7CLLA`. Verificado: sin `DBInstanceAutomatedBackups`.
- La KMS key de ese backup (`f1b7ec12-...`) es administrada por AWS
  (`alias/aws/rds`, sin costo mensual) y la VPC antigua (`vpc-0e07df46...`) ya no
  existe.
- `terraform/environments/qa/backend.auto.tfvars` se conservo intencionalmente
  (contiene la contrasena de Gmail); borrarlo si no se va a redeployar.

> Desde el despliegue del 2026-12-03, el bucket S3 y su contenido son gestionados por
> Terraform. El borrado manual del paso 3 queda solo como respaldo.
