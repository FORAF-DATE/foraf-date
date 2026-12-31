import http from 'k6/http';

// Retina is one of the five specialties seeded by both the medp and the catalog migrations.
const SEEDED_RETINA_SPECIALTY_ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02';
const DAY_MILLIS = 24 * 60 * 60 * 1000;

export const config = {
    baseUrl: url('PAY_LOAD_BASE_URL'),
    authBaseUrl: url('PAY_LOAD_AUTH_BASE_URL'),
    patientsBaseUrl: url('PAY_LOAD_PATIENTS_BASE_URL'),
    medpBaseUrl: url('PAY_LOAD_MEDP_BASE_URL'),
    catalogBaseUrl: url('PAY_LOAD_CATALOG_BASE_URL'),
    paymentsBaseUrl: url('PAY_LOAD_PAYMENTS_BASE_URL'),
    receptionistUsername: __ENV.PAY_LOAD_RECEPTIONIST_USERNAME || '',
    receptionistPassword: __ENV.PAY_LOAD_RECEPTIONIST_PASSWORD || '',
    adminUsername: __ENV.PAY_LOAD_ADMIN_USERNAME || '',
    adminPassword: __ENV.PAY_LOAD_ADMIN_PASSWORD || '',
    patientPassword: __ENV.PAY_LOAD_PATIENT_PASSWORD || '',
    runId: __ENV.PAY_LOAD_RUN_ID || `${Date.now()}`,
    maxVus: positiveNumber('PAY_LOAD_MAX_VUS', 5),
    rampDuration: __ENV.PAY_LOAD_RAMP_DURATION || '5s',
    steadyDuration: __ENV.PAY_LOAD_STEADY_DURATION || '10s',
    p95ThresholdMs: positiveNumber('PAY_LOAD_P95_THRESHOLD_MS', 1000),
    // A payment goes through several services before it is answered.
    writeP95ThresholdMs: positiveNumber('PAY_LOAD_WRITE_P95_THRESHOLD_MS', 2000),
    errorRateThreshold: positiveNumber('PAY_LOAD_ERROR_RATE_THRESHOLD', 0.01),
};

export const APPT_API = `${config.baseUrl}/api/v1/appointments`;
export const API = `${config.paymentsBaseUrl}/api/v1/payments`;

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

export function authorized(token, extra = {}) {
    return {
        headers: Object.assign({
            Authorization: `Bearer ${token}`,
            'Content-Type': 'application/json',
            Accept: 'application/json',
        }, extra),
        timeout: '30s',
    };
}

function sessionToken(path, body) {
    const response = http.post(`${config.authBaseUrl}/api/auth/${path}`, JSON.stringify(body),
        { headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1' }, timeout: '30s' });
    const token = response.status === 200 ? response.cookies.foraf_session?.[0]?.value : null;
    if (!token) {
        throw new Error(`Sign-in through ${path} failed with HTTP ${response.status}`);
    }
    return token;
}

function expect(response, status, what) {
    if (response.status !== status) {
        throw new Error(`${what} failed with HTTP ${response.status}`);
    }
    return response;
}

export function isoDate(daysAhead) {
    return new Date(Date.now() + daysAhead * DAY_MILLIS).toISOString().slice(0, 10);
}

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

/** A new account with a patient profile, because only patients with a profile can book. */
function createPatient(index) {
    const username = `payload${config.runId.slice(-10)}${index}`;
    const password = config.patientPassword;
    expect(http.post(`${config.authBaseUrl}/api/auth/patients/registration`,
        JSON.stringify({ username, password, passwordConfirmation: password }),
        { headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1' }, timeout: '30s' }),
    201, 'Patient registration');
    const token = sessionToken('patients/login', { username, password });
    expect(http.post(`${config.patientsBaseUrl}/api/patients`,
        JSON.stringify({
            fullName: 'Paciente de prueba',
            identificationNumber: cedulaFor(index),
            birthDate: '1990-01-01',
            mobileNumber: '0900000000',
            contactEmail: `foraf.load+pay${config.runId.slice(-8)}${index}@gmail.com`,
            address: `Prueba de carga ${index}`,
        }),
        authorized(token, { 'X-Session-Request': '1' })), 201, 'Patient profile');
    return { token, identification: cedulaFor(index) };
}

/** A specialist of the run's own, open every day, so that no run competes with another for the slots. */
function createSpecialist(adminToken) {
    const uuid = 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'
        .replace(/x/g, () => Math.floor(Math.random() * 16).toString(16));
    const specialists = `${config.medpBaseUrl}/api/v1/medical-professionals/specialists`;
    const created = expect(http.post(specialists, JSON.stringify({
        authUserId: uuid,
        fullName: 'K6 Payments Specialist',
        professionalLicenseNumber: `K6-PAY-${config.runId.slice(-12)}`,
        specialtyIds: [SEEDED_RETINA_SPECIALTY_ID],
    }), authorized(adminToken)), 201, 'Specialist setup').json();
    expect(http.put(`${specialists}/${created.id}/schedules`, JSON.stringify({
        schedules: [1, 2, 3, 4, 5].map((dayOfWeek) => ({ dayOfWeek, startTime: '08:00', endTime: '15:00' })),
    }), authorized(adminToken)), 200, 'Schedule setup');
    return created.id;
}

/** A new database starts with a price of zero, and nothing can be charged until it has one. */
function ensurePrice(adminToken) {
    const price = `${config.catalogBaseUrl}/api/v1/catalog/price`;
    if (expect(http.get(price, authorized(adminToken)), 200, 'Price lookup').json('price') > 0) {
        return;
    }
    expect(http.put(price, JSON.stringify({ price: 15 }), authorized(adminToken)), 200, 'Price setup');
}

/** Holds one slot for a new patient: an appointment waiting to be paid. */
function awaitingPayment(data, index, startAt) {
    const patient = createPatient(index);
    const held = expect(http.post(`${APPT_API}/holds`,
        JSON.stringify({ specialistId: data.specialistId, serviceId: data.serviceId, startAt }),
        authorized(patient.token, { 'Idempotency-Key': `${config.runId}-hold-${index}` })), 201, 'Slot hold');
    return Object.assign(patient, { appointmentId: held.json('id') });
}

export function prepare() {
    if (!config.baseUrl || !config.authBaseUrl || !config.patientsBaseUrl || !config.medpBaseUrl
        || !config.catalogBaseUrl || !config.paymentsBaseUrl || !config.adminUsername || !config.adminPassword
        || !config.receptionistUsername || !config.receptionistPassword || config.patientPassword.length < 15) {
        throw new Error('PAY_LOAD_* URLs, staff credentials and a 15-character patient password are required');
    }
    const adminToken = sessionToken('staff/login',
        { username: config.adminUsername, password: config.adminPassword });
    const receptionToken = sessionToken('staff/login',
        { username: config.receptionistUsername, password: config.receptionistPassword });
    const service = expect(http.get(`${config.catalogBaseUrl}/api/v1/services`, authorized(adminToken)), 200,
        'Service list').json().find((candidate) => candidate.active
        && (candidate.specialtyId === SEEDED_RETINA_SPECIALTY_ID
            || (candidate.compatibleSpecialtyIds || []).includes(SEEDED_RETINA_SPECIALTY_ID)));
    if (!service) {
        throw new Error('No active seeded service matches the specialty');
    }
    ensurePrice(adminToken);
    const data = { adminToken, receptionToken, serviceId: service.id, specialistId: createSpecialist(adminToken) };
    // From the third day on, so that the patient is still in time to cancel and get the money back.
    const query = `specialistId=${data.specialistId}&serviceId=${service.id}&from=${isoDate(3)}&to=${isoDate(9)}`;
    const probe = createPatient(0);
    const slots = expect(http.get(`${APPT_API}/availability?${query}`, authorized(probe.token)), 200,
        'Availability setup').json();
    if (slots.length < config.maxVus * 2 + 2) {
        throw new Error(`Only ${slots.length} free slots for ${config.maxVus * 2 + 2} appointments`);
    }
    data.cash = [];
    data.online = [];
    for (let index = 1; index <= config.maxVus; index += 1) {
        data.cash.push(awaitingPayment(data, index, slots[index - 1].start));
        data.online.push(awaitingPayment(data, config.maxVus + index, slots[config.maxVus + index - 1].start));
    }
    warmUp(data, slots[config.maxVus * 2].start, slots[config.maxVus * 2 + 1].start);
    return data;
}

/**
 * Services that have just started answer their first requests several times slower. Both ways of paying are used
 * a few times before anything is measured, on two appointments of their own.
 */
function warmUp(data, cashStart, onlineStart) {
    const cash = awaitingPayment(data, config.maxVus * 2 + 1, cashStart);
    const online = awaitingPayment(data, config.maxVus * 2 + 2, onlineStart);
    const pay = (token, path, patient) => http.post(`${API}/${path}`,
        JSON.stringify({ appointmentId: patient.appointmentId }),
        authorized(token, { 'Idempotency-Key': `${config.runId}-warm-${path.replace('/', '-')}` }));
    let started;
    for (let request = 0; request < 10; request += 1) {
        pay(data.receptionToken, 'counter', cash);
        started = pay(online.token, 'intents', online);
        http.get(`${API}/movements`, authorized(data.receptionToken));
    }
    if (started.status === 201) {
        http.post(`${API}/intents/${started.json('payment.paymentId')}/cancel`, null, authorized(online.token));
    }
}

export function deactivateSpecialist(data) {
    http.patch(`${config.medpBaseUrl}/api/v1/medical-professionals/specialists/${data.specialistId}/status`,
        JSON.stringify({ status: 'INACTIVE' }), authorized(data.adminToken));
}
