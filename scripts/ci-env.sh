#!/usr/bin/env bash
# Writes the Compose env file for test containers. Passwords are new on every run.
set -euo pipefail

output=${1:?Usage: ci-env.sh <output-file>}
password=$(openssl rand -hex 16)

cat > "$output" <<EOF
POSTGRES_DB=ms_auth
POSTGRES_USER=ms_auth_user
POSTGRES_PASSWORD=$password
DB_PORT=5434
DB_NAME=ms_auth
DB_USER=ms_auth_user
DB_PASSWORD=$password
PATIENTS_DB_PORT=5435
PATIENTS_DB_NAME=ms_patients
PATIENTS_DB_USER=ms_patients_user
PATIENTS_DB_PASSWORD=$password
MEDP_DB_PORT=5436
MEDP_DB_NAME=ms_medp_db
MEDP_DB_USER=ms_medp_user
MEDP_DB_PASSWORD=$password
MEDP_REDIS_PORT=6380
MEDP_RABBITMQ_PORT=5673
MEDP_RABBITMQ_USER=ms_medp_user
MEDP_RABBITMQ_PASSWORD=$password
SRVC_DB_PORT=5437
SRVC_DB_NAME=ms_service_catalog
SRVC_DB_USER=ms_srvc_user
SRVC_DB_PASSWORD=$password
SRVC_REDIS_PORT=6381
APPT_DB_NAME=ms_appointments
APPT_DB_USER=ms_appt_user
APPT_DB_PASSWORD=$password
MREC_DB_NAME=ms_medical_records
MREC_DB_USER=ms_mrec_user
MREC_DB_PASSWORD=$password
CORD_DB_NAME=ms_clinical_orders
CORD_DB_USER=ms_cord_user
CORD_DB_PASSWORD=$password
MEDP_INTERNAL_SHARED_SECRET=$password
SRVC_MEDP_INTERNAL_SHARED_SECRET=$password
SRVC_INTERNAL_SHARED_SECRET=$password
PATIENTS_INTERNAL_SHARED_SECRET=$password
APPT_INTERNAL_SHARED_SECRET=$password
PATIENTS_PORT=8081
WEB_PORT=4173
AUTH_CORS_ALLOWED_ORIGINS=http://localhost,https://localhost,http://localhost:4173,http://localhost:5173,http://127.0.0.1:4173,http://127.0.0.1:5173,capacitor://localhost,android-app://org.forafdate.patient
EOF
