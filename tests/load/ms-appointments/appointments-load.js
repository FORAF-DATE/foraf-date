import { check, fail, sleep } from 'k6';
import http from 'k6/http';
import { Counter, Rate, Trend } from 'k6/metrics';
import { API, authorized, config, deactivateSpecialist, isoDate, prepare } from './common.js';

const availabilityDuration = new Trend('appt_availability_duration', true);
const bookingDuration = new Trend('appt_booking_duration', true);
const failures = new Rate('appt_unexpected_answers');
const booked = new Counter('appt_booked');
const doubleBooked = new Counter('appt_double_booked');
const onBoard = new Counter('appt_on_board');

// A taken slot answers 409, which is the expected result for everyone but one.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 399 }, 409));

export const options = {
    setupTimeout: '2m',
    scenarios: {
        availability: {
            executor: 'ramping-vus',
            exec: 'availability',
            stages: [
                { duration: config.rampDuration, target: config.maxVus },
                { duration: config.steadyDuration, target: config.maxVus },
            ],
        },
        // Every virtual user goes for the same slot at each step: exactly one of them may get it.
        booking: {
            executor: 'per-vu-iterations',
            exec: 'booking',
            vus: config.maxVus,
            iterations: config.contestedSlots,
        },
    },
    thresholds: {
        appt_availability_duration: [`p(95)<${config.p95ThresholdMs}`],
        appt_booking_duration: [`p(95)<${config.p95ThresholdMs}`],
        appt_unexpected_answers: [`rate<${config.errorRateThreshold}`],
        appt_booked: [`count==${config.contestedSlots}`],
        appt_double_booked: ['count==0'],
        appt_on_board: [`count==${config.contestedSlots}`],
    },
};

export function setup() {
    return prepare();
}

function patientToken(data) {
    return data.patients[__VU % data.patients.length];
}

export function availability(data) {
    const response = http.get(`${API}/availability?${data.query}`, authorized(patientToken(data)));
    availabilityDuration.add(response.timings.duration);
    failures.add(!check(response, { 'free slots listed': (r) => r.status === 200 }));
    sleep(1);
}

export function booking(data) {
    // One patient per virtual user: a patient cannot hold two slots at once.
    const token = data.patients[(__VU - 1) % data.patients.length];
    const held = http.post(`${API}/holds`, JSON.stringify({
        specialistId: data.specialistId,
        serviceId: data.serviceId,
        startAt: data.slots[__ITER],
    }), authorized(token, { 'Idempotency-Key': `${config.runId}-${__VU}-${__ITER}` }));
    bookingDuration.add(held.timings.duration);
    failures.add(!check(held, { 'slot held or already taken': (r) => r.status === 201 || r.status === 409 }));
    if (held.status === 201) {
        const confirmed = http.post(`${API}/${held.json('id')}/confirm`, null, authorized(token));
        if (!check(confirmed, { 'hold confirmed': (r) => r.status === 200 })) {
            fail(`Confirmation failed with HTTP ${confirmed.status}`);
        }
        booked.add(1);
    }
    sleep(0.5);
}

/** Reads the clinic's own view of the week and looks for two appointments at the same time. */
export function teardown(data) {
    const times = [];
    for (let day = 2; day <= 8; day += 1) {
        const query = `{ dayBoard(date: "${isoDate(day)}", specialistId: "${data.specialistId}") { startAt } }`;
        const response = http.post(`${API}/graphql`, JSON.stringify({ query }), authorized(data.adminToken));
        const entries = response.status === 200 ? response.json('data.dayBoard') : null;
        if (!entries) {
            deactivateSpecialist(data);
            fail(`The day board could not be read (HTTP ${response.status})`);
        }
        entries.forEach((entry) => times.push(entry.startAt));
    }
    onBoard.add(times.length);
    doubleBooked.add(times.length - new Set(times).size);
    deactivateSpecialist(data);
}

export function handleSummary(data) {
    const summary = {
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        runId: config.runId,
        virtualUsers: config.maxVus,
        contestedSlots: config.contestedSlots,
        metrics: {
            availabilityDuration: data.metrics.appt_availability_duration?.values,
            bookingDuration: data.metrics.appt_booking_duration?.values,
            unexpectedAnswers: data.metrics.appt_unexpected_answers?.values,
            booked: data.metrics.appt_booked?.values,
            doubleBooked: data.metrics.appt_double_booked?.values,
            onBoard: data.metrics.appt_on_board?.values,
        },
    };
    return {
        '/results/summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-Appointments k6 load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
