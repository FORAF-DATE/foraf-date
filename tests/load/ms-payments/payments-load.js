import { check, sleep } from 'k6';
import http from 'k6/http';
import { Counter, Rate, Trend } from 'k6/metrics';
import { API, APPT_API, authorized, config, deactivateSpecialist, prepare } from './common.js';

const writeDuration = new Trend('pay_write_duration', true);
const readDuration = new Trend('pay_read_duration', true);
const failures = new Rate('pay_unexpected_answers');
const secondAttempts = new Counter('pay_second_online_payments');
const extraCharges = new Counter('pay_extra_charges');
const missingCharges = new Counter('pay_missing_charges');
const deliveries = new Counter('pay_refunds_delivered');
const receipts = new Counter('pay_receipts_verified');

// A repeated charge or delivery answers 409, which is what keeps the money right.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 399 }, 409));

export const options = {
    setupTimeout: '3m',
    teardownTimeout: '3m',
    scenarios: {
        // Every virtual user charges the same appointment at once: it may be charged only once.
        cashDesk: { executor: 'per-vu-iterations', exec: 'cashDesk', vus: config.maxVus, iterations: config.maxVus },
        // Each patient asks again and again for the same online payment.
        online: { executor: 'per-vu-iterations', exec: 'online', vus: config.maxVus, iterations: 5 },
        reads: {
            executor: 'ramping-vus',
            exec: 'reads',
            stages: [
                { duration: config.rampDuration, target: config.maxVus },
                { duration: config.steadyDuration, target: config.maxVus },
            ],
        },
    },
    thresholds: {
        pay_write_duration: [`p(95)<${config.writeP95ThresholdMs}`],
        pay_read_duration: [`p(95)<${config.p95ThresholdMs}`],
        pay_unexpected_answers: [`rate<${config.errorRateThreshold}`],
        pay_second_online_payments: ['count==0'],
        pay_extra_charges: ['count==0'],
        pay_missing_charges: ['count==0'],
        pay_refunds_delivered: [`count==${config.maxVus}`],
        pay_receipts_verified: [`count==${config.maxVus}`],
    },
};

export function setup() {
    return prepare();
}

function record(trend, response, name, statuses) {
    trend.add(response.timings.duration);
    failures.add(!check(response, { [name]: (r) => statuses.includes(r.status) }));
    return response;
}

function payment(token, path, appointmentId, key) {
    return record(writeDuration, http.post(`${API}/${path}`, JSON.stringify({ appointmentId }),
        authorized(token, { 'Idempotency-Key': key })), `${path} answered`, [201, 409]);
}

export function cashDesk(data) {
    const appointment = data.cash[__ITER];
    payment(data.receptionToken, 'counter', appointment.appointmentId, `${config.runId}-cash-${__VU}-${__ITER}`);
}

let firstPaymentId;

export function online(data) {
    const patient = data.online[(__VU - 1) % data.online.length];
    const started = payment(patient.token, 'intents', patient.appointmentId, `${config.runId}-online-${__VU}`);
    if (started.status === 201) {
        const paymentId = started.json('payment.paymentId');
        if (firstPaymentId && firstPaymentId !== paymentId) {
            secondAttempts.add(1);
        }
        firstPaymentId = paymentId;
    }
    sleep(0.5);
}

export function reads(data) {
    const patient = data.cash[(__VU - 1) % data.cash.length];
    const staff = authorized(data.receptionToken);
    record(readDuration, http.get(`${API}/me`, authorized(patient.token)), 'own payments listed', [200]);
    record(readDuration, http.get(`${API}/movements`, staff), 'movements of the day listed', [200]);
    record(readDuration, http.get(`${API}/movements/daily-closing`, staff), 'daily totals read', [200]);
    record(readDuration, http.get(`${API}/refunds/pending-authorization`, authorized(data.adminToken)),
        'authorizations listed', [200]);
    sleep(1);
}

/** Repeats a request until it has what it was waiting for: confirmations and receipts arrive as events. */
function until(request, ready) {
    for (let attempt = 0; attempt < 30; attempt += 1) {
        const response = request();
        if (ready(response)) {
            return response;
        }
        sleep(1);
    }
    return null;
}

function verifyReceipt(token, paymentId) {
    const document = until(() => http.get(`${API}/${paymentId}/receipt`, authorized(token)),
        (r) => r.status === 200);
    const verified = document
        && http.get(`${API}/receipts/verify/${document.json('verificationCode')}`);
    if (verified && verified.status === 200) {
        receipts.add(1);
    }
}

/** The patient cancels and the desk hands the cash back, asked for several times at once. */
function refund(data, patient, paymentId) {
    const cancelled = until(() => http.post(`${APPT_API}/${patient.appointmentId}/cancel`, null,
        authorized(patient.token)), (r) => r.status === 200);
    const due = cancelled && until(
        () => http.get(`${API}/refunds/lookup?identification=${patient.identification}`,
            authorized(data.receptionToken)),
        (r) => r.status === 200 && r.json('refunds').some((found) => found.authorized));
    if (!due) {
        return;
    }
    const url = `${API}/${paymentId}/refunds/delivery`;
    const answers = http.batch([1, 2, 3].map(() => ['POST', url, null, authorized(data.receptionToken)]));
    deliveries.add(answers.filter((r) => r.status === 200).length);
}

export function teardown(data) {
    const response = http.get(`${API}/movements`, authorized(data.receptionToken));
    const movements = response.status === 200 ? response.json() : [];
    data.cash.forEach((patient) => {
        const charges = movements.filter((movement) => movement.appointmentId === patient.appointmentId
            && movement.type === 'CHARGE');
        extraCharges.add(Math.max(0, charges.length - 1));
        missingCharges.add(charges.length === 0 ? 1 : 0);
        if (charges.length > 0) {
            verifyReceipt(patient.token, charges[0].paymentId);
            refund(data, patient, charges[0].paymentId);
        }
    });
    data.online.forEach((patient) => {
        const current = http.get(`${API}/appointments/${patient.appointmentId}`, authorized(patient.token));
        if (current.status === 200) {
            http.post(`${API}/intents/${current.json('paymentId')}/cancel`, null, authorized(patient.token));
        }
    });
    deactivateSpecialist(data);
}

export function handleSummary(data) {
    const metrics = {};
    Object.keys(data.metrics).filter((name) => name.startsWith('pay_'))
        .forEach((name) => { metrics[name] = data.metrics[name].values; });
    const summary = {
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        runId: config.runId,
        virtualUsers: config.maxVus,
        metrics,
    };
    return {
        '/results/summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-Payments k6 load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
