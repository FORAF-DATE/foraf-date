import http from 'k6/http';

// Retina is one of the five specialties seeded by the catalog migrations (and by MS-MedicalProfessionals).
const SEEDED_RETINA_SPECIALTY_ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02';

export const config = {
    baseUrl: (__ENV.SRVC_LOAD_BASE_URL || '').replace(/\/+$/, ''),
    authBaseUrl: (__ENV.SRVC_LOAD_AUTH_BASE_URL || '').replace(/\/+$/, ''),
    medpBaseUrl: (__ENV.SRVC_LOAD_MEDP_BASE_URL || '').replace(/\/+$/, ''),
    adminUsername: __ENV.SRVC_LOAD_ADMIN_USERNAME || '',
    adminPassword: __ENV.SRVC_LOAD_ADMIN_PASSWORD || '',
    specialtyId: __ENV.SRVC_LOAD_SPECIALTY_ID || SEEDED_RETINA_SPECIALTY_ID,
    grpcAddress: __ENV.SRVC_LOAD_GRPC_ADDRESS || 'ms-service-catalog:9093',
    runId: __ENV.SRVC_LOAD_RUN_ID || `${Date.now()}${Math.floor(Math.random() * 1000)}`,
    maxVus: positiveInteger('SRVC_LOAD_MAX_VUS', 5),
    rampDuration: __ENV.SRVC_LOAD_RAMP_DURATION || '5s',
    steadyDuration: __ENV.SRVC_LOAD_STEADY_DURATION || '10s',
    p95ThresholdMs: positiveNumber('SRVC_LOAD_P95_THRESHOLD_MS', 1000),
    errorRateThreshold: rateThreshold(),
};

function positiveInteger(name, fallback) {
    const raw = __ENV[name];
    if (!raw) {
        return fallback;
    }
    const value = Number(raw);
    if (!Number.isInteger(value) || value < 1) {
        throw new Error(`${name} must be a positive integer`);
    }
    return value;
}

function positiveNumber(name, fallback) {
    const raw = __ENV[name];
    if (!raw) {
        return fallback;
    }
    const value = Number(raw);
    if (!Number.isFinite(value) || value <= 0) {
        throw new Error(`${name} must be greater than zero`);
    }
    return value;
}

function rateThreshold() {
    const raw = __ENV.SRVC_LOAD_ERROR_RATE_THRESHOLD;
    const value = raw ? Number(raw) : 0.01;
    if (!Number.isFinite(value) || value < 0 || value > 1) {
        throw new Error('SRVC_LOAD_ERROR_RATE_THRESHOLD must be between 0 and 1');
    }
    return value;
}

function validateConfiguration() {
    if (!config.baseUrl || !config.authBaseUrl || !config.medpBaseUrl) {
        throw new Error('SRVC_LOAD_BASE_URL, SRVC_LOAD_AUTH_BASE_URL and SRVC_LOAD_MEDP_BASE_URL are required');
    }
    if (!config.adminUsername || !config.adminPassword) {
        throw new Error('SRVC_LOAD_ADMIN_* credentials are required');
    }
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(config.specialtyId)) {
        throw new Error('SRVC_LOAD_SPECIALTY_ID must be the UUID of an existing, active specialty');
    }
}

export function authorized(token) {
    const headers = { 'Content-Type': 'application/json', Accept: 'application/json' };
    if (token) {
        headers.Authorization = `Bearer ${token}`;
    }
    return { headers, timeout: '30s' };
}

export function responseJson(response) {
    try {
        return response.json();
    } catch (error) {
        return null;
    }
}

export function catalogUrl(path) {
    return `${config.baseUrl}${path}`;
}

function staffLogin(username, password) {
    const login = http.post(
        `${config.authBaseUrl}/api/auth/staff/login`,
        JSON.stringify({ username, password }),
        { headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1' }, timeout: '30s' },
    );
    const token = login.status === 200 ? login.cookies.foraf_session?.[0]?.value : null;
    if (!token) {
        throw new Error(`Staff login for ${username} failed with HTTP ${login.status}`);
    }
    return token;
}

/** The body of a service create or update; the duration is the only value the load run changes. */
export function serviceBody(code, name, durationMinutes = 30) {
    return JSON.stringify({
        specialtyId: config.specialtyId,
        code,
        name,
        description: 'k6 load test service',
        durationMinutes,
        requiresPreparation: false,
    });
}

/**
 * Signs in the seeded staff accounts through MS-Auth and creates one isolated service per virtual user, so that
 * a virtual user's service change only evicts the compatibility cache entries of its own service.
 */
export function prepareServices(count) {
    validateConfiguration();
    const adminToken = staffLogin(config.adminUsername, config.adminPassword);
    const runSuffix = config.runId.replace(/[^A-Za-z0-9]/g, '').slice(-12).toUpperCase();

    const services = [];
    for (let index = 1; index <= count; index += 1) {
        const code = `K6-${runSuffix}-${String(index).padStart(3, '0')}`;
        const name = `K6 Load Service ${runSuffix} ${index}`;
        const response = http.post(catalogUrl('/api/v1/services'), serviceBody(code, name), authorized(adminToken));
        const created = response.status === 201 ? responseJson(response) : null;
        if (!created || !created.id) {
            throw new Error(`Service setup failed with HTTP ${response.status}`);
        }
        services.push({ id: created.id, code, name });
    }
    return { adminToken, services, specialistId: createSpecialist(adminToken, runSuffix), runId: config.runId };
}

function specialistsUrl(suffix = '') {
    return `${config.medpBaseUrl}/api/v1/medical-professionals/specialists${suffix}`;
}

/** Registers a specialist in MS-MedicalProfessionals, so the catalog has one whose services it can list. */
function createSpecialist(adminToken, runSuffix) {
    const authUserId = 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'
        .replace(/x/g, () => Math.floor(Math.random() * 16).toString(16));
    const response = http.post(
        specialistsUrl(),
        JSON.stringify({
            authUserId,
            fullName: 'K6 Catalog Specialist',
            professionalLicenseNumber: `K6-SRVC-${runSuffix}`,
            specialtyIds: [config.specialtyId],
        }),
        authorized(adminToken),
    );
    const created = response.status === 201 ? responseJson(response) : null;
    if (!created || !created.id) {
        throw new Error(`Specialist setup failed with HTTP ${response.status}`);
    }
    return created.id;
}

/** Deactivates what the run created so it stays out of the public catalog and directory. */
export function deactivateServices(data) {
    for (const service of data.services) {
        http.patch(
            catalogUrl(`/api/v1/services/${service.id}/status`),
            JSON.stringify({ active: false }),
            authorized(data.adminToken),
        );
    }
    http.patch(
        specialistsUrl(`/${data.specialistId}/status`),
        JSON.stringify({ status: 'INACTIVE' }),
        authorized(data.adminToken),
    );
}
