import { check, sleep } from 'k6';
import encoding from 'k6/encoding';
import http from 'k6/http';
import { Rate, Trend } from 'k6/metrics';

// An order is issued only during a consultation, which cannot be started at an arbitrary time. The load is therefore
// the reads of the ophthalmologist, the patient and whoever checks a QR, plus the refusal of an order too early.
const SEEDED_RETINA_SPECIALTY_ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02';
const DAY_MILLIS = 24 * 60 * 60 * 1000;

const config = {
    baseUrl: url('CORD_LOAD_BASE_URL'),
    authBaseUrl: url('CORD_LOAD_AUTH_BASE_URL'),
    patientsBaseUrl: url('CORD_LOAD_PATIENTS_BASE_URL'),
    medpBaseUrl: url('CORD_LOAD_MEDP_BASE_URL'),
    catalogBaseUrl: url('CORD_LOAD_CATALOG_BASE_URL'),
    apptBaseUrl: url('CORD_LOAD_APPT_BASE_URL'),
    paymentsBaseUrl: url('CORD_LOAD_PAYMENTS_BASE_URL'),
    adminUsername: __ENV.CORD_LOAD_ADMIN_USERNAME || '',
    adminPassword: __ENV.CORD_LOAD_ADMIN_PASSWORD || '',
    doctorUsername: __ENV.CORD_LOAD_OPHTHALMOLOGIST_USERNAME || '',
    doctorPassword: __ENV.CORD_LOAD_OPHTHALMOLOGIST_PASSWORD || '',
    patientPassword: __ENV.CORD_LOAD_PATIENT_PASSWORD || '',
    runId: __ENV.CORD_LOAD_RUN_ID || `${Date.now()}`,
    maxVus: positiveNumber('CORD_LOAD_MAX_VUS', 5),
    rampDuration: __ENV.CORD_LOAD_RAMP_DURATION || '5s',
    steadyDuration: __ENV.CORD_LOAD_STEADY_DURATION || '10s',
    p95ThresholdMs: positiveNumber('CORD_LOAD_P95_THRESHOLD_MS', 1000),
    errorRateThreshold: positiveNumber('CORD_LOAD_ERROR_RATE_THRESHOLD', 0.01),
};

const ORDERS = `${config.baseUrl}/api/v1/orders`;
const APPOINTMENTS = `${config.apptBaseUrl}/api/v1/appointments`;

const pendingDuration = new Trend('cord_pending_duration', true);
const patientOrdersDuration = new Trend('cord_patient_orders_duration', true);
const myOrdersDuration = new Trend('cord_my_orders_duration', true);
const verifyDuration = new Trend('cord_verify_duration', true);
const refusedOrderDuration = new Trend('cord_refused_order_duration', true);
const failures = new Rate('cord_unexpected_answers');

function url(name) {
    return (__ENV[name] || '').replace(/\/+$/, '');
}

function positiveNumber(name, fallback) {
    const value = Number(__ENV[name] || fallback);
    if (!Number.isFinite(value) || value <= 0) {
        throw new Error(`${name} must be greater than zero`);
    }
    return value;
}

// An order refused outside a consultation answers 409 and an unknown code 404: both are the expected results.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 399 }, 404, 409));

const stages = [
    { duration: config.rampDuration, target: config.maxVus },
    { duration: config.steadyDuration, target: config.maxVus },
];
const threshold = [`p(95)<${config.p95ThresholdMs}`];

export const options = {
    setupTimeout: '2m',
    scenarios: {
        ophthalmologist: { executor: 'ramping-vus', exec: 'ophthalmologist', stages },
        patient: { executor: 'ramping-vus', exec: 'patient', stages },
    },
    thresholds: {
        cord_pending_duration: threshold,
        cord_patient_orders_duration: threshold,
        cord_my_orders_duration: threshold,
        cord_verify_duration: threshold,
        cord_refused_order_duration: threshold,
        cord_unexpected_answers: [`rate<${config.errorRateThreshold}`],
    },
};

function authorized(token, extra = {}) {
    return {
        headers: Object.assign({
            Authorization: `Bearer ${token}`,
            'Content-Type': 'application/json',
            Accept: 'application/json',
        }, extra),
        timeout: '30s',
    };
}

function expect(response, status, what) {
    if (response.status !== status) {
        throw new Error(`${what} failed with HTTP ${response.status}`);
    }
    return response;
}

const ANONYMOUS = { headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1' }, timeout: '30s' };

function sessionToken(path, username, password) {
    const response = http.post(`${config.authBaseUrl}/api/auth/${path}`, JSON.stringify({ username, password }),
        ANONYMOUS);
    const token = response.status === 200 ? response.cookies.foraf_session?.[0]?.value : null;
    if (!token) {
        throw new Error(`Sign-in through ${path} failed with HTTP ${response.status}`);
    }
    return token;
}

const subjectOf = (token) => JSON.parse(encoding.b64decode(token.split('.')[1], 'rawurl', 's')).sub;
const isoDate = (daysAhead) => new Date(Date.now() + daysAhead * DAY_MILLIS).toISOString().slice(0, 10);

function cedulaFor(index) {
    const seed = Number(config.runId.replace(/\D/g, '').slice(-9));
    const firstNine = `17${String((seed + index) % 10000000).padStart(7, '0')}`;
    let sum = 0;
    for (let position = 0; position < 9; position += 1) {
        const weighted = Number(firstNine[position]) * (position % 2 === 0 ? 2 : 1);
        sum += weighted > 9 ? weighted - 9 : weighted;
    }
    return `${firstNine}${(10 - (sum % 10)) % 10}`;
}

function createPatient(index) {
    const username = `cordload${config.runId.slice(-10)}${index}`;
    const password = config.patientPassword;
    expect(http.post(`${config.authBaseUrl}/api/auth/patients/registration`,
        JSON.stringify({ username, password, passwordConfirmation: password }), ANONYMOUS),
    201, 'Patient registration');
    const token = sessionToken('patients/login', username, password);
    expect(http.post(`${config.patientsBaseUrl}/api/patients`, JSON.stringify({
        fullName: 'Paciente de prueba',
        identificationNumber: cedulaFor(index),
        birthDate: '1990-01-01',
        mobileNumber: '0900000000',
        contactEmail: `foraf.load+cord${config.runId.slice(-8)}${index}@gmail.com`,
        address: `Prueba de carga ${index}`,
    }), authorized(token, { 'X-Session-Request': '1' })), 201, 'Patient profile');
    return token;
}

/** The specialist profile of the test ophthalmologist, created and given working hours only when it lacks them. */
function ownSpecialist(adminToken, doctorToken) {
    const specialists = `${config.medpBaseUrl}/api/v1/medical-professionals/specialists`;
    let response = http.get(`${specialists}/me`, authorized(doctorToken));
    if (response.status === 404) {
        response = expect(http.post(specialists, JSON.stringify({
            authUserId: subjectOf(doctorToken),
            fullName: 'K6 Orders Specialist',
            professionalLicenseNumber: `K6-CORD-${config.runId.slice(-12)}`,
            specialtyIds: [SEEDED_RETINA_SPECIALTY_ID],
        }), authorized(adminToken)), 201, 'Specialist setup');
    }
    const id = response.json('id');
    const schedules = expect(http.get(`${specialists}/${id}/schedules`, authorized(adminToken)), 200,
        'Schedule list').json();
    if ((schedules.schedules || schedules).length === 0) {
        expect(http.put(`${specialists}/${id}/schedules`, JSON.stringify({
            schedules: [1, 2, 3, 4, 5].map((dayOfWeek) => ({ dayOfWeek, startTime: '08:00', endTime: '15:00' })),
        }), authorized(adminToken)), 200, 'Schedule setup');
    }
    return id;
}

/** Books one appointment with the specialist, paid at the counter where appointments require payment. */
function book(adminToken, token, specialistId, serviceId, startAt, index) {
    const held = expect(http.post(`${APPOINTMENTS}/holds`, JSON.stringify({ specialistId, serviceId, startAt }),
        authorized(token, { 'Idempotency-Key': `cord-${config.runId}-${index}` })), 201, 'Hold');
    const id = held.json('id');
    const confirmed = http.post(`${APPOINTMENTS}/${id}/confirm`, null, authorized(token));
    if (confirmed.status !== 200) {
        expect(http.post(`${config.paymentsBaseUrl}/api/v1/payments/counter`, JSON.stringify({ appointmentId: id }),
            authorized(adminToken, { 'Idempotency-Key': `cord-pay-${config.runId}-${index}` })), 201,
        'Counter payment');
        // The payment confirms the appointment through an event.
        sleep(5);
    }
    return id;
}

export function setup() {
    if (!config.baseUrl || !config.authBaseUrl || !config.patientsBaseUrl || !config.medpBaseUrl
        || !config.catalogBaseUrl || !config.apptBaseUrl || !config.adminUsername || !config.adminPassword
        || !config.doctorUsername || !config.doctorPassword || config.patientPassword.length < 15) {
        throw new Error('CORD_LOAD_* URLs, staff credentials and a 15-character patient password are required');
    }
    const adminToken = sessionToken('staff/login', config.adminUsername, config.adminPassword);
    const doctorToken = sessionToken('staff/login', config.doctorUsername, config.doctorPassword);
    const specialistId = ownSpecialist(adminToken, doctorToken);
    const patients = [];
    for (let index = 1; index <= config.maxVus; index += 1) {
        patients.push(createPatient(index));
    }
    const services = expect(http.get(`${config.catalogBaseUrl}/api/v1/services`, authorized(adminToken)), 200,
        'Service list').json().filter((candidate) => candidate.active);
    const service = services.find((candidate) => (http.get(`${APPOINTMENTS}/specialists?serviceId=${candidate.id}`,
        authorized(patients[0])).json() || []).some((specialist) => specialist.id === specialistId));
    if (!service) {
        throw new Error('No active service is attended by the test ophthalmologist');
    }
    const slots = expect(http.get(`${APPOINTMENTS}/availability?specialistId=${specialistId}`
        + `&serviceId=${service.id}&from=${isoDate(2)}&to=${isoDate(12)}`, authorized(patients[0])), 200,
    'Availability').json();
    if (slots.length < patients.length) {
        throw new Error(`Only ${slots.length} free slots for ${patients.length} patients`);
    }
    const appointments = patients.map((token, index) => ({
        id: book(adminToken, token, specialistId, service.id, slots[index].start, index),
        patientId: subjectOf(token),
    }));
    warmUp(doctorToken, patients[0], appointments[0]);
    return { doctorToken, patients, appointments };
}

/** The first requests of freshly started services are far slower; they are made before measuring. */
function warmUp(doctorToken, patientToken, appointment) {
    for (let round = 0; round < 40; round += 1) {
        http.get(`${ORDERS}/patients/${appointment.patientId}`, authorized(doctorToken));
        http.get(`${ORDERS}/pending-review`, authorized(doctorToken));
        http.get(`${ORDERS}/me`, authorized(patientToken));
        http.get(`${ORDERS}/verify/unknown`);
        http.post(ORDERS, JSON.stringify({ appointmentId: appointment.id, type: 'REFERRAL', description: 'Warm up' }),
            authorized(doctorToken, { 'Idempotency-Key': `cord-warm-${config.runId}-${round}` }));
        sleep(0.5);
    }
}

function measure(response, trend, status, name) {
    trend.add(response.timings.duration);
    failures.add(!check(response, { [name]: (r) => r.status === status }));
}

export function ophthalmologist(data) {
    const appointment = data.appointments[__VU % data.appointments.length];
    const token = data.doctorToken;
    measure(http.get(`${ORDERS}/pending-review`, authorized(token)), pendingDuration, 200, 'pending results read');
    measure(http.get(`${ORDERS}/patients/${appointment.patientId}`, authorized(token)),
        patientOrdersDuration, 200, 'orders of a patient read');
    measure(http.post(ORDERS, JSON.stringify({
        appointmentId: appointment.id, type: 'REFERRAL', description: 'Load test',
    }), authorized(token, { 'Idempotency-Key': `cord-issue-${config.runId}-${__VU}-${__ITER}` })),
    refusedOrderDuration, 409, 'order refused outside a consultation');
    sleep(1);
}

export function patient(data) {
    const token = data.patients[__VU % data.patients.length];
    measure(http.get(`${ORDERS}/me`, authorized(token)), myOrdersDuration, 200, 'own orders read');
    measure(http.get(`${ORDERS}/verify/unknown`), verifyDuration, 404, 'unknown code checked');
    sleep(1);
}

/** Frees the booked times. */
export function teardown(data) {
    data.appointments.forEach((appointment, index) => {
        http.post(`${APPOINTMENTS}/${appointment.id}/cancel`, null, authorized(data.patients[index]));
    });
}

export function handleSummary(data) {
    const summary = {
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        runId: config.runId,
        virtualUsers: config.maxVus,
        metrics: {
            pendingDuration: data.metrics.cord_pending_duration?.values,
            patientOrdersDuration: data.metrics.cord_patient_orders_duration?.values,
            myOrdersDuration: data.metrics.cord_my_orders_duration?.values,
            verifyDuration: data.metrics.cord_verify_duration?.values,
            refusedOrderDuration: data.metrics.cord_refused_order_duration?.values,
            unexpectedAnswers: data.metrics.cord_unexpected_answers?.values,
        },
    };
    return {
        '/results/summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-Clinical-Orders k6 load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
