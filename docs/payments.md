# MS-Payments

Port 8085. Payments for appointments, in Stripe test mode (`PAY_GATEWAY=stripe`) or with a gateway that moves no money (`fake`, default).

## Endpoints (`/api/v1/payments`)

| Method and path | Role | Use |
|---|---|---|
| `POST /intents` | Patient (own appointment) | Start or continue an online payment. Returns the payment and the gateway `clientSecret` |
| `POST /intents/{paymentId}/cancel` | Patient (own) | Give an attempt up |
| `POST /counter` | Receptionist, administrator | Register a cash payment |
| `GET /appointments/{appointmentId}` | Patient (own), receptionist, administrator | Active payment of an appointment |
| `GET /me` | Patient | Own payments, newest first, with `refundDeadline` after a no-show ("My movements") |
| `GET /refunds/pending-authorization` | Administrator | No-shows that can still be authorized ("Reembolsos por autorizar"), the ones about to run out first |
| `POST /{paymentId}/refunds/authorization` | Administrator | Authorize a no-show refund, with `{"reason":"..."}` |
| `GET /refunds/lookup?identification=` | Receptionist, administrator | Cash refunds of a patient by identification number (10 digits); `authorized` says whether it can be delivered |
| `POST /{paymentId}/refunds/delivery` | Receptionist, administrator | Confirm that the cash was handed out |
| `GET /movements?date=` | Receptionist, administrator | Charges and refunds of a day (`yyyy-MM-dd`, today by default), oldest first |
| `GET /movements/daily-closing?date=` | Receptionist, administrator | Collected, refunded and balance of the day, for `cash`, `online` and `total` |
| `POST /webhooks/stripe` | Signature | Results from Stripe |

`POST /intents` and `POST /counter` take `{"appointmentId":"..."}` and an `Idempotency-Key` header (8 to 100 characters).

Errors: 400, 401, 403, 404, 409 (not payable, already being paid or price not set), 502 (rejected by the gateway), 503 (gateway, appointments or price not available).

## Receipts

- Every charge gets a payment receipt and every refund a voucher, saved as `receipts/{paymentId}-CHARGE.json` (or `-REFUND.json`) in S3. A job saves the missing ones every 5 seconds, so nothing is lost while S3 or MS-Appointments is down.
- `GET /{paymentId}/receipt` and `/receipt.pdf` (`?type=REFUND` for the voucher): the patient sees their own, reception and administrator any. While it does not exist they answer 202 with `"code":"BEING_GENERATED"`. The PDF is drawn by the function below.
- The function (`functions/receipt-pdf`) takes each `.json` announced by S3 through SQS and writes the `.pdf` next to it. Its QR opens `RECEIPT_VERIFY_BASE_URL/verify/{code}` (default `http://localhost:5173`); that page is built in FOR-354. In AWS the handler is `src/handler.handler`. Locally `ms-pay-receipt-pdf` in Compose runs it against Moto and retries a failed message after 30 seconds. Tests: `npm test` in its folder (needs Docker).
- `GET /receipts/verify/{code}` is public: number, type, date and `VALID` or `REFUNDED`.
- Locally S3 is Moto (`ms-pay-s3` in Compose). It keeps files in memory: they are gone when it restarts.

## Behaviour

- Only a held, unpaid appointment with a price above 0.00 is charged.
- While an attempt is open the payment is shown as `PENDING`.
- A rejected attempt ends as `CANCELLED`; a new one can be started while the slot is held.
- When the patient cancels an attempt, the payment becomes `CANCELLED` and the slot is released at once. A rejected card keeps it until the hold ends. An abandoned attempt and an expired hold leave the payment `CANCELLED`.
- Before charging, the slot is held for 6 minutes; if the gateway is unavailable, for 30.
- Every status change is stored together with its event and published to the Kafka topic `payments.events` (key: appointment), with `eventId`, `type`, `paymentId`, `appointmentId`, `patientId`, `status` and `occurredAt`. While Kafka is down the event waits.

## Paying from Web and Android

With `APPT_PAYMENT_REQUIRED=true` choosing a time opens the appointment in «Mis citas» with the amount and Stripe's card field (`VITE_STRIPE_PUBLISHABLE_KEY`); otherwise «Confirmar cita» stays. After a rejected card the app waits for the server to close that attempt and opens another. If payments fail, the held slot stays in «Mis citas» to retry.

## Refunds

- A refused authorization or delivery answers 409 with a `code`: `NOT_ELIGIBLE`, `WINDOW_CLOSED`, `ALREADY_AUTHORIZED`, `NOT_AUTHORIZED` or `ALREADY_DELIVERED`. There is no delivery code: the patient is found by identification number.

- From `appointments.events`: `AppointmentCancelled` and `AppointmentPaymentNotApplied` turn a `PAID` payment into `REFUND_PENDING`, for the amount that was paid. A charge that arrives after the attempt was given up is recorded and refunded too.
- An online refund is a RabbitMQ job (`payments.refunds`) that calls the gateway and ends as `REFUNDED`. After 5 failed attempts it stays `REFUND_PENDING` and the job goes to `payments.refunds.dlq`. Stripe also reports a refund that finishes later (`refund.updated`): the webhook must be subscribed to it.
- An online refund still pending is asked for again every `PAY_REFUND_RETRY_INTERVAL` (15 minutes), so it finishes by itself after a longer gateway outage; its old job stays in the dead letter queue as a record.
- A cash refund stays `REFUND_PENDING` until reception delivers it.
- `AppointmentNoShow` keeps the payment `PAID` until `PAY_REFUND_WINDOW` (3 days) after the appointment time; then it becomes `FORFEITED` (checked every `PAY_FORFEIT_INTERVAL`, 5 minutes).

## Dependencies

MS-Appointments (`PAY_APPOINTMENTS_BASE_URL`, secret `APPT_INTERNAL_SHARED_SECRET`), Service Catalog price over gRPC (`PAY_CATALOG_GRPC_ADDRESS`, with the user's token), MS-Patients (`PAY_PATIENTS_BASE_URL`, secret `PATIENTS_INTERNAL_SHARED_SECRET`), MS-Auth, DynamoDB, S3 (`PAY_S3_ENDPOINT`, `PAY_S3_BUCKET`, `PAY_S3_CREATE_BUCKET`), Kafka and RabbitMQ.

At start MS-Payments touches its database, MS-Appointments, the catalog and the gateway with reads that change nothing, so the first payment does not pay for opening them.

Patients see their payments and refunds in «Mis movimientos» (Web and Android), open each receipt and download its PDF; on Android the app offers the file through the system sheet. The QR of a receipt opens the public route `/verify/{code}`, whose base address is `RECEIPT_VERIFY_BASE_URL`.

On Desktop, reception and administration charge in cash inside the booking window, hand cash refunds out in «Caja», where the movements and totals of a day also show, and only the administrator authorizes refunds of missed appointments. The build reads `VITE_PAYMENTS_API_BASE_URL`. Web and Android say when an appointment or a movement was paid at the clinic.

A not-attended appointment can be rescheduled or cancelled by the patient, reception or administration, with no deadline. Cancelling it counts as the clinic's cancellation, so the refund is automatic.

A patient who checks in and goes away before being seen is recorded by reception («Se retiró») and counts as a no-show, so there is no automatic refund. A consultation nobody finishes is closed as attended when the clinic day ends.

## Changes the clinic makes

Pending appointments are flagged to be rescheduled (no deadline, refunded if nobody moves them) when a schedule is blocked, a day or a specialist is deactivated, the hours of a day are shortened, a specialist stops performing a service, or a service is deactivated. Disabling a specialist's account on Desktop also deactivates their profile. MS-Medical-Professionals tells MS-Appointments through `medp.schedule.events`, only with `MEDP_SCHEDULE_EVENTS_ENABLED=true`. Reschedules made by staff do not use up the patient's two. Web, Android and Desktop warn before booking an appointment that can no longer be changed.

## End-to-end tests

`tests/e2e/web/payments.spec.ts` and `tests/e2e/desktop/payments.spec.ts` cover the six payment stories. They run only with `E2E_PAYMENTS=true`, `APPT_PAYMENT_REQUIRED=true`, `PAY_GATEWAY=stripe`, test keys and, for Web, `stripe listen`; CI leaves payments off, so run them locally. The authorization of a missed appointment needs a check-in and is skipped outside 05:00–13:00 of a weekday.

## Load tests

`tests/load/ms-payments/` (k6, fake gateway): several requests charge the same appointment at once, one online
attempt is asked for again and again, the reading endpoints are ramped, and each cash refund is delivered three
times at once. The 95th percentile must stay under 1 s for reads and 2 s for payments. It fails on a second charge, a second online payment or a second delivery. The refund
authorization is not covered: it needs a checked-in appointment.

```bash
docker compose --profile '*' run --rm --no-deps ms-pay-k6
```
