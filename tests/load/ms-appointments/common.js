import http from 'k6/http';

// Retina is one of the five specialties seeded by both the medp and the catalog migrations.
const SEEDED_RETINA_SPECIALTY_ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02';
const DAY_MILLIS = 24 * 60 * 60 * 1000;

export const config = {
    baseUrl: url('APPT_LOAD_BASE_URL'),
    authBaseUrl: url('APPT_LOAD_AUTH_BASE_URL'),
    patientsBaseUrl: url('APPT_LOAD_PATIENTS_BASE_URL'),
    medpBaseUrl: url('APPT_LOAD_MEDP_BASE_URL'),
    catalogBaseUrl: url('APPT_LOAD_CATALOG_BASE_URL'),
    adminUsername: __ENV.APPT_LOAD_ADMIN_USERNAME || '',
    adminPassword: __ENV.APPT_LOAD_ADMIN_PASSWORD || '',
    patientPassword: __ENV.APPT_LOAD_PATIENT_PASSWORD || '',
    runId: __ENV.APPT_LOAD_RUN_ID || `${Date.now()}`,
    maxVus: positiveNumber('APPT_LOAD_MAX_VUS', 5),
    contestedSlots: positiveNumber('APPT_LOAD_CONTESTED_SLOTS', 20),
    rampDuration: __ENV.APPT_LOAD_RAMP_DURATION || '5s',
    steadyDuration: __ENV.APPT_LOAD_STEADY_DURATION || '10s',
    p95ThresholdMs: positiveNumber('APPT_LOAD_P95_THRESHOLD_MS', 1000),
    errorRateThreshold: positiveNumber('APPT_LOAD_ERROR_RATE_THRESHOLD', 0.01),
};

export const API = `${config.baseUrl}/api/v1/appointments`;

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
    const username = `apptload${config.runId.slice(-10)}${index}`;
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
            contactEmail: `foraf.load+${config.runId.slice(-8)}${index}@gmail.com`,
            address: `Prueba de carga ${index}`,
        }),
        authorized(token, { 'X-Session-Request': '1' })), 201, 'Patient profile');
    return token;
}

/** A specialist of the run's own, open every day, so that no run competes with another for the slots. */
function createSpecialist(adminToken) {
    const uuid = 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'
        .replace(/x/g, () => Math.floor(Math.random() * 16).toString(16));
    const specialists = `${config.medpBaseUrl}/api/v1/medical-professionals/specialists`;
    const created = expect(http.post(specialists, JSON.stringify({
        authUserId: uuid,
        fullName: 'K6 Appointments Specialist',
        professionalLicenseNumber: `K6-APPT-${config.runId.slice(-12)}`,
        specialtyIds: [SEEDED_RETINA_SPECIALTY_ID],
    }), authorized(adminToken)), 201, 'Specialist setup').json();
    expect(http.put(`${specialists}/${created.id}/schedules`, JSON.stringify({
        schedules: [1, 2, 3, 4, 5, 6, 7].map((dayOfWeek) => ({ dayOfWeek, startTime: '07:30', endTime: '15:00' })),
    }), authorized(adminToken)), 200, 'Schedule setup');
    return created.id;
}

export function prepare() {
    if (!config.baseUrl || !config.authBaseUrl || !config.patientsBaseUrl || !config.medpBaseUrl
        || !config.catalogBaseUrl || !config.adminUsername || !config.adminPassword
        || config.patientPassword.length < 15) {
        throw new Error('APPT_LOAD_* URLs, administrator credentials and a 15-character patient password are required');
    }
    const adminToken = sessionToken('staff/login',
        { username: config.adminUsername, password: config.adminPassword });
    const service = expect(http.get(`${config.catalogBaseUrl}/api/v1/services`, authorized(adminToken)), 200,
        'Service list').json().find((candidate) => candidate.active
        && (candidate.specialtyId === SEEDED_RETINA_SPECIALTY_ID
            || (candidate.compatibleSpecialtyIds || []).includes(SEEDED_RETINA_SPECIALTY_ID)));
    if (!service) {
        throw new Error('No active seeded service matches the specialty');
    }
    const specialistId = createSpecialist(adminToken);
    const patients = [];
    for (let index = 1; index <= config.maxVus; index += 1) {
        patients.push(createPatient(index));
    }
    const query = `specialistId=${specialistId}&serviceId=${service.id}&from=${isoDate(2)}&to=${isoDate(8)}`;
    const slots = expect(http.get(`${API}/availability?${query}`, authorized(patients[0])), 200,
        'Availability setup').json();
    if (slots.length < config.contestedSlots) {
        throw new Error(`Only ${slots.length} free slots for ${config.contestedSlots} contested ones`);
    }
    return {
        adminToken, patients, specialistId, serviceId: service.id, query,
        slots: slots.slice(0, config.contestedSlots).map((slot) => slot.start),
    };
}

export function deactivateSpecialist(data) {
    http.patch(`${config.medpBaseUrl}/api/v1/medical-professionals/specialists/${data.specialistId}/status`,
        JSON.stringify({ status: 'INACTIVE' }), authorized(data.adminToken));
}
