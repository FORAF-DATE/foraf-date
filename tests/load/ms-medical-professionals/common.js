import encoding from 'k6/encoding';
import http from 'k6/http';

// Retina is one of the five specialties seeded by both the medp and the catalog migrations.
const SEEDED_RETINA_SPECIALTY_ID = '3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02';

export const config = {
    baseUrl: (__ENV.MEDP_LOAD_BASE_URL || '').replace(/\/+$/, ''),
    authBaseUrl: (__ENV.MEDP_LOAD_AUTH_BASE_URL || '').replace(/\/+$/, ''),
    adminUsername: __ENV.MEDP_LOAD_ADMIN_USERNAME || '',
    adminPassword: __ENV.MEDP_LOAD_ADMIN_PASSWORD || '',
    ophthalmologistUsername: __ENV.MEDP_LOAD_OPHTHALMOLOGIST_USERNAME || '',
    ophthalmologistPassword: __ENV.MEDP_LOAD_OPHTHALMOLOGIST_PASSWORD || '',
    specialtyId: __ENV.MEDP_LOAD_SPECIALTY_ID || '',
    catalogBaseUrl: (__ENV.MEDP_LOAD_CATALOG_BASE_URL || '').replace(/\/+$/, ''),
    catalogSpecialtyId: __ENV.MEDP_LOAD_CATALOG_SPECIALTY_ID || SEEDED_RETINA_SPECIALTY_ID,
    runId: __ENV.MEDP_LOAD_RUN_ID || `${Date.now()}${Math.floor(Math.random() * 1000)}`,
    maxVus: positiveInteger('MEDP_LOAD_MAX_VUS', 5),
    rampDuration: __ENV.MEDP_LOAD_RAMP_DURATION || '5s',
    steadyDuration: __ENV.MEDP_LOAD_STEADY_DURATION || '10s',
    p95ThresholdMs: positiveNumber('MEDP_LOAD_P95_THRESHOLD_MS', 1000),
    errorRateThreshold: rateThreshold(),
};

const DIRECTORY = '/api/v1/medical-professionals/specialists';

/** Slot queries are only exercised when MS-Service-Catalog is configured, because they need a catalog service. */
export const slotsEnabled = Boolean(config.catalogBaseUrl);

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
    const raw = __ENV.MEDP_LOAD_ERROR_RATE_THRESHOLD;
    const value = raw ? Number(raw) : 0.01;
    if (!Number.isFinite(value) || value < 0 || value > 1) {
        throw new Error('MEDP_LOAD_ERROR_RATE_THRESHOLD must be between 0 and 1');
    }
    return value;
}

function validateConfiguration() {
    if (!config.baseUrl || !config.authBaseUrl) {
        throw new Error('MEDP_LOAD_BASE_URL and MEDP_LOAD_AUTH_BASE_URL are required');
    }
    if (!config.adminUsername || !config.adminPassword
        || !config.ophthalmologistUsername || !config.ophthalmologistPassword) {
        throw new Error('MEDP_LOAD_ADMIN_* and MEDP_LOAD_OPHTHALMOLOGIST_* credentials are required');
    }
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(config.specialtyId)) {
        throw new Error('MEDP_LOAD_SPECIALTY_ID must be the UUID of an existing specialty');
    }
}

export function authorized(token) {
    return {
        headers: {
            Authorization: `Bearer ${token}`,
            'Content-Type': 'application/json',
            Accept: 'application/json',
        },
        timeout: '30s',
    };
}

export function responseJson(response) {
    try {
        return response.json();
    } catch (error) {
        return null;
    }
}

export function specialistsUrl(suffix = '') {
    return `${config.baseUrl}${DIRECTORY}${suffix}`;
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

function randomUuid() {
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (char) => {
        const digit = Math.floor(Math.random() * 16);
        return (char === 'x' ? digit : (digit & 0x3) | 0x8).toString(16);
    });
}

/**
 * Signs in the seeded staff accounts through MS-Auth and registers one isolated specialist per virtual user.
 * Specialists use unique license numbers derived from the run id so repeated runs never collide.
 */
export function prepareSpecialists(count) {
    validateConfiguration();
    const adminToken = staffLogin(config.adminUsername, config.adminPassword);
    const ophthalmologistToken = staffLogin(config.ophthalmologistUsername, config.ophthalmologistPassword);
    const runSuffix = config.runId.replace(/[^A-Za-z0-9]/g, '').slice(-12).toUpperCase();

    // Slot queries need a catalog service that the specialists' specialties can perform.
    const service = slotsEnabled ? createCatalogService(adminToken, runSuffix) : null;
    const specialtyIds = slotsEnabled && config.catalogSpecialtyId !== config.specialtyId
        ? [config.specialtyId, config.catalogSpecialtyId]
        : [config.specialtyId];

    const specialists = [];
    for (let index = 1; index <= count; index += 1) {
        const response = http.post(
            specialistsUrl(),
            JSON.stringify({
                authUserId: randomUuid(),
                fullName: `K6 Load Specialist ${index}`,
                professionalLicenseNumber: `K6-${runSuffix}-${String(index).padStart(3, '0')}`,
                specialtyIds,
            }),
            authorized(adminToken),
        );
        const created = response.status === 201 ? responseJson(response) : null;
        if (!created || !created.id) {
            throw new Error(`Specialist setup failed with HTTP ${response.status}`);
        }
        specialists.push({ id: created.id });
    }
    ensureOwnProfile(ophthalmologistToken, specialtyIds, runSuffix);
    return { adminToken, ophthalmologistToken, specialists, service, runId: config.runId };
}

/** The seeded ophthalmologist needs a profile of their own to read it back during the run. */
function ensureOwnProfile(token, specialtyIds, runSuffix) {
    const existing = http.get(specialistsUrl('/me'), authorized(token));
    if (existing.status === 200) {
        return;
    }
    const authUserId = JSON.parse(encoding.b64decode(token.split('.')[1], 'rawurl', 's')).sub;
    const response = http.post(
        specialistsUrl(),
        JSON.stringify({
            authUserId,
            fullName: 'K6 Load Ophthalmologist',
            professionalLicenseNumber: `K6-${runSuffix}-OWN`,
            specialtyIds,
        }),
        authorized(token),
    );
    if (response.status !== 201) {
        throw new Error(`Own profile setup failed with HTTP ${response.status} (GET answered ${existing.status})`);
    }
}

function createCatalogService(adminToken, runSuffix) {
    const response = http.post(
        `${config.catalogBaseUrl}/api/v1/services`,
        JSON.stringify({
            specialtyId: config.catalogSpecialtyId,
            code: `K6-MEDP-${runSuffix}`,
            name: `K6 Medp Load Service ${runSuffix}`,
            description: 'k6 load test service',
            durationMinutes: 30,
            requiresPreparation: false,
        }),
        authorized(adminToken),
    );
    const created = response.status === 201 ? responseJson(response) : null;
    if (!created || !created.id) {
        throw new Error(`Catalog service setup failed with HTTP ${response.status}`);
    }
    return { id: created.id };
}

/** Deactivates the specialists and the catalog service created by the run so they stay out of public lists. */
export function deactivateSpecialists(data) {
    if (data.service) {
        http.patch(
            `${config.catalogBaseUrl}/api/v1/services/${data.service.id}/status`,
            JSON.stringify({ active: false }),
            authorized(data.adminToken),
        );
    }
    for (const specialist of data.specialists) {
        http.patch(
            specialistsUrl(`/${specialist.id}/status`),
            JSON.stringify({ status: 'INACTIVE' }),
            authorized(data.adminToken),
        );
    }
}
