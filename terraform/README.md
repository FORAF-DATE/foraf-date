# Terraform para foraf-date-qa

El entorno de QA está en `environments/qa/`. Crea una VPC nueva en `us-east-1`, dos subredes aisladas y dos instancias privadas de RDS PostgreSQL `16.16` para `ms_auth` y `ms_patients`. Cada base tiene su propio grupo de seguridad, inicialmente sin reglas de entrada. RDS administra las contraseñas maestras en AWS Secrets Manager.

## Estructura de carpetas

```text
terraform/
|-- environments/
|   `-- qa/
|       |-- main.tf          # Configuración de QA y llamadas a los módulos
|       |-- moved.tf         # Migración de direcciones del estado anterior
|       |-- outputs.tf       # ID de la VPC y datos de conexión de RDS
|       |-- providers.tf     # Proveedor AWS y cuenta permitida
|       `-- variables.tf     # Región, cuenta, clase y versión de PostgreSQL
|-- modules/
|   |-- database/           # RDS, grupo de subredes y grupos de seguridad
|   `-- network/            # VPC, subredes aisladas y tablas de rutas
`-- scripts/
    |-- start.sh            # Inicializa, prepara el plan y permite aplicarlo
    `-- destroy.sh          # Inicializa y muestra el plan de eliminación
```

Cada módulo contiene `main.tf`, `variables.tf` y `outputs.tf`. Si ya aplicaste la configuración anterior, conserva el mismo estado en `environments/qa/` y genera un plan nuevo. Los bloques `moved` enlazan los recursos registrados con sus direcciones en los módulos. Revisa que la reorganización no proponga reemplazos.

Los recursos de Terraform que admiten etiquetas llevan un `Name` distinguible con el prefijo `foraf-date-qa`. Las subredes son `foraf-date-qa-private-db-subnet-1` y `foraf-date-qa-private-db-subnet-2`. La tabla de rutas, el grupo de subredes de RDS y los grupos de seguridad tienen nombres que indican su función. Las asociaciones entre subredes y tabla de rutas se identifican por los IDs de los recursos que enlazan.

## Ejecutar con los scripts

En Windows, abre Git Bash y ejecuta el script que necesites desde la raíz del repositorio. Ambos entran automáticamente a `environments/qa/`, seleccionan el perfil `default` y prueban el acceso a AWS en `us-east-1`.

```bash
bash terraform/scripts/start.sh
```

`start.sh` ejecuta `terraform init`, `terraform validate` y `terraform plan`. Revisa el plan y escribe `yes` para ejecutar `terraform apply` con ese plan. Al terminar se muestran las salidas de QA.

Antes de generar y aplicar el plan, `start.sh` busca la VPC `foraf-date-qa` en `us-east-1`. Si ya existe, el script sigue únicamente si su ID está registrado en el estado de QA. Si hay varias coincidencias o AWS rechaza la consulta, el script se detiene. Usa este script para desplegar con esta comprobación y comparte el estado antes de desplegar desde otra máquina o desde CI.

```bash
bash terraform/scripts/destroy.sh
```

`destroy.sh` ejecuta `terraform init` y `terraform destroy`. Terraform muestra qué va a eliminar y pide confirmación.

Desde PowerShell, llama al Bash de Git directamente si `bash` abre WSL. Ejecuta solo el comando que corresponda:

```powershell
& 'C:\Program Files\Git\bin\bash.exe' 'terraform/scripts/start.sh'
& 'C:\Program Files\Git\bin\bash.exe' 'terraform/scripts/destroy.sh'
```

Si terminó tu sesión de AWS Academy, pulsa **Start Lab** en el mismo Learner Lab. Abre **AWS Details → AWS CLI** y actualiza las tres credenciales temporales del bloque `[default]` en `%USERPROFILE%\.aws\credentials`. Guarda el archivo y vuelve a ejecutar el script.

Los pasos manuales de abajo muestran los comandos equivalentes para PowerShell.

## 1. Preparar PowerShell

Entra directamente a la carpeta del entorno. Usa el perfil de AWS CLI que ya configuraste y verifica que la cuenta sea `590183758160`.

```powershell
Set-Location 'C:\Users\javie\Downloads\foraf-date\terraform\environments\qa'
$env:AWS_PROFILE = 'default'
aws sts get-caller-identity --region us-east-1
terraform init
terraform validate
```

La clase por defecto es `db.t3.micro`. Puedes comprobar si RDS la ofrece para esa versión y con almacenamiento `gp3`:

```powershell
aws rds describe-orderable-db-instance-options --engine postgres --engine-version 16.16 --db-instance-class db.t3.micro --region us-east-1 --query "OrderableDBInstanceOptions[?StorageType=='gp3'].DBInstanceClass" --output text
```

Si la consulta no devuelve opciones, verifica una clase compatible y usa `"-var=db_instance_class=CLASE"` al generar el plan.

## 2. Revisar el plan y crear los recursos

```powershell
terraform plan "-out=qa.tfplan"
```

Desde un estado vacío, el plan inicial debe indicar `11 to add, 0 to change, 0 to destroy`. Verifica que incluya una VPC nueva y las dos RDS con `publicly_accessible = false`. Si coincide, aplica el plan guardado:

```powershell
terraform apply "qa.tfplan"
```

Este paso crea los recursos en AWS y puede generar cargos. Los permisos de creación del rol se comprueban durante el `apply`. Cuando termine, consulta el ID de la VPC y los endpoints de RDS:

```powershell
terraform output
```

## 3. Eliminar los recursos de la prueba

Desde la misma carpeta, con el mismo perfil de AWS y el mismo estado:

```powershell
terraform init
terraform state list
terraform destroy
```

Revisa los recursos registrados y el plan de eliminación. Escribe `yes` cuando Terraform solicite confirmación si la lista coincide con los recursos de QA que quieres borrar. Al terminar, vuelve a ejecutar `terraform state list`. Si la eliminación se completó, la lista quedará vacía.

RDS guarda un snapshot final por base antes de eliminarla. Los snapshots quedan en AWS y pueden generar cargos. Si repites el ciclo de creación y eliminación, un snapshot previo con el mismo identificador final puede impedir el siguiente `destroy`.

## Estado local y GitHub Actions

Conserva `terraform.tfstate` para gestionar o eliminar los recursos de esta prueba. El `.gitignore` en la raíz del repositorio excluye el estado local, los planes guardados, los archivos `.tfvars` y la carpeta generada `.terraform/`. Incluye `environments/qa/.terraform.lock.hcl` en Git para que todos usen la misma versión del proveedor de AWS.

Antes de desplegar desde GitHub Actions, configura un backend remoto compartido con bloqueo y migra el estado si ya creaste recursos desde tu máquina.
