# MS-Clinical-Orders

Exam orders and external referrals: the ophthalmologist issues an order during the consultation, the patient downloads it as a PDF with a QR code and uploads the results, and the ophthalmologist reviews or returns them. Java 21, Spring Boot, PostgreSQL, RabbitMQ, Kafka, S3, port 8087.

## Run locally

It needs MS-Auth, MS-Patients, MS-MedicalProfessionals, MS-Appointments, RabbitMQ and Kafka. Set the `CORD_*` variables of `.env` and add its profile to the others:

```powershell
$P = "--profile","patients","--profile","medp","--profile","srvc","--profile","appt","--profile","pay","--profile","cord"
docker compose @P up -d --build --wait
```

Swagger UI: <http://localhost:8087/swagger-ui.html>. A local S3 stand-in keeps the files in memory. Tests (Docker required): `npm run test -w @foraf-date/ms-clinical-orders`.

## Load test

`tests/load/ms-clinical-orders` reads the pending results, the orders of a patient and the public check, and expects `409` for an order outside a consultation (issuing one needs a consultation in progress). Settings are `CORD_LOAD_*`; the summary goes to `artifacts/load-tests/ms-clinical-orders/summary.json`. With the services running:

```powershell
docker compose @P --profile load-test run --rm --no-deps ms-cord-k6
```
