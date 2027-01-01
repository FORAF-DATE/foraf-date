# MS-Medical-Records

Clinical record of each consultation: the ophthalmologist of the appointment writes a draft, signs it and can only add notes afterwards; the patient reads their own signed records. Java 21, Spring Boot, PostgreSQL, RabbitMQ, port 8086.

## Run locally

It needs MS-Auth, MS-MedicalProfessionals, MS-Appointments and RabbitMQ. Set the `MREC_*` variables of `.env` and add its profile to the others:

```powershell
$P = "--profile","patients","--profile","medp","--profile","srvc","--profile","appt","--profile","pay","--profile","mrec"
docker compose @P up -d --build --wait kafka ms-medp-rabbitmq n8n
docker compose @P up -d --build --wait
```

Swagger UI: <http://localhost:8086/swagger-ui.html>. Tests (Docker required): `npm run test -w @foraf-date/ms-medical-records`.

## Load test

`tests/load/ms-medical-records` reads the history and the records as the ophthalmologist and the patient, and expects `409` for a draft outside a consultation (writing needs a consultation in progress). It books one appointment per patient and cancels them at the end. Settings are `MREC_LOAD_*`; the summary goes to `artifacts/load-tests/ms-medical-records/summary.json`. With the services running:

```powershell
docker compose @P --profile load-test run --rm --no-deps ms-mrec-k6
```

## API (`/api/v1/records`)

| Method and route | Who | Use |
|---|---|---|
| `GET /patients/{patientId}/history` | Ophthalmologist with an appointment with the patient | Appointments and their records |
| `GET /consultations/by-appointment/{appointmentId}` | Same | One appointment and its record |
| `PUT /consultations/by-appointment/{appointmentId}` | Ophthalmologist of the appointment, only while it is in consultation | Create or update the draft |
| `POST /consultations/{id}/sign` | Same | Sign |
| `POST /consultations/{id}/addenda` | Same | Add a note, visible or not to the patient |
| `GET /me`, `GET /me/{id}` | Patient | Own signed records |
| `GET /stream` | Both | Server-Sent Events: `records-changed` |

Drafts and addenda send `version`, the one that was read, so two screens never overwrite each other. Signed records are also protected by database triggers. Events `consultation.signed` and `consultation.amended` leave through an outbox to the `records.events` exchange, with identifiers only.
