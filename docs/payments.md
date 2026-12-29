# MS-Payments

Port 8085. Payments for appointments, in Stripe test mode (`PAY_GATEWAY=stripe`) or with a gateway that moves no money (`fake`, default).

## Endpoints (`/api/v1/payments`)

| Method and path | Role | Use |
|---|---|---|
| `POST /intents` | Patient (own appointment) | Start or continue an online payment. Returns the payment and the gateway `clientSecret` |
| `POST /intents/{paymentId}/cancel` | Patient (own) | Give an attempt up |
| `POST /counter` | Receptionist, administrator | Register a cash payment |
| `GET /appointments/{appointmentId}` | Patient (own), receptionist, administrator | Active payment of an appointment |
| `GET /me` | Patient | Own payments, newest first |
| `POST /webhooks/stripe` | Signature | Results from Stripe |

`POST /intents` and `POST /counter` take `{"appointmentId":"..."}` and an `Idempotency-Key` header (8 to 100 characters).

Errors: 400, 401, 403, 404, 409 (not payable, already being paid or price not set), 502 (rejected by the gateway), 503 (gateway, appointments or price not available).

## Behaviour

- Only a held, unpaid appointment with a price above 0.00 is charged.
- While an attempt is open the payment is shown as `PENDING`.
- A rejected attempt ends as `CANCELLED`; a new one can be started while the slot is held.
- When the patient cancels an attempt, the payment becomes `CANCELLED` and the slot is released at once. A rejected card keeps it until the hold ends. An abandoned attempt and an expired hold leave the payment `CANCELLED`.
- Before charging, the slot is held for 10 minutes; if the gateway is unavailable, for 30.
- Every status change is stored together with its event and published to the Kafka topic `payments.events` (key: appointment), with `eventId`, `type`, `paymentId`, `appointmentId`, `patientId`, `status` and `occurredAt`. While Kafka is down the event waits.

## Dependencies

MS-Appointments (`PAY_APPOINTMENTS_BASE_URL`, secret `APPT_INTERNAL_SHARED_SECRET`), Service Catalog price over gRPC (`PAY_CATALOG_GRPC_ADDRESS`, with the user's token), MS-Auth, DynamoDB and Kafka.
