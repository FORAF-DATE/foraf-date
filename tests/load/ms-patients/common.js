import http from 'k6/http';

export const config = {
    patientsBaseUrl: (__ENV.PATIENTS_LOAD_BASE_URL || '').replace(/\/+$/, ''),
    authBaseUrl: (__ENV.PATIENTS_LOAD_AUTH_BASE_URL || '').replace(/\/+$/, ''),
    usernamePrefix: __ENV.PATIENTS_LOAD_USERNAME_PREFIX || '',
    password: __ENV.PATIENTS_LOAD_AUTH_PASSWORD || '',
    gmailBase: (__ENV.PATIENTS_LOAD_GMAIL_BASE || '').trim(),
    runId: __ENV.PATIENTS_LOAD_RUN_ID || `${Date.now()}-${Math.floor(Math.random() * 1000)}`,
    maxVus: positiveInteger('PATIENTS_LOAD_MAX_VUS', 5),
    rampDuration: __ENV.PATIENTS_LOAD_RAMP_DURATION || '5s',
    steadyDuration: __ENV.PATIENTS_LOAD_STEADY_DURATION || '10s',
    p95ThresholdMs: positiveNumber('PATIENTS_LOAD_P95_THRESHOLD_MS', 1000),
    errorRateThreshold: rateThreshold(),
    webhookMode: __ENV.PATIENTS_LOAD_WEBHOOK_MODE || '',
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
    const raw = __ENV.PATIENTS_LOAD_ERROR_RATE_THRESHOLD;
    const value = raw ? Number(raw) : 0.01;
    if (!Number.isFinite(value) || value < 0 || value > 1) {
        throw new Error('PATIENTS_LOAD_ERROR_RATE_THRESHOLD must be between 0 and 1');
    }
    return value;
}

export function assertMode(expected) {
    const actual = __ENV.PATIENTS_LOAD_MODE || 'load';
    if (actual !== expected) {
        throw new Error(`This script requires PATIENTS_LOAD_MODE=${expected}`);
    }
}

function validateConfiguration() {
    const expectedWebhookMode = (__ENV.PATIENTS_LOAD_MODE || 'load') === 'load' ? 'test-sink' : 'n8n';
    if (config.webhookMode !== expectedWebhookMode) {
        throw new Error(`Selected test mode requires PATIENTS_LOAD_WEBHOOK_MODE=${expectedWebhookMode}`);
    }
    if (!config.patientsBaseUrl || !config.authBaseUrl) {
        throw new Error('PATIENTS_LOAD_BASE_URL and PATIENTS_LOAD_AUTH_BASE_URL are required');
    }
    if (!/^[A-Za-z0-9._-]{4,20}$/.test(config.usernamePrefix)) {
        throw new Error('PATIENTS_LOAD_USERNAME_PREFIX must contain 4-20 letters, digits, dots, underscores or hyphens');
    }
    if (config.password.length < 15 || config.password.length > 128) {
        throw new Error('PATIENTS_LOAD_AUTH_PASSWORD must be 15-128 characters');
    }
    if (!/^[^@\s]+@gmail\.com$/i.test(config.gmailBase)) {
        throw new Error('PATIENTS_LOAD_GMAIL_BASE must be a Gmail address reserved for testing');
    }
}

function usernameFor(index, runId) {
    const runSuffix = runId.replace(/[^A-Za-z0-9]/g, '').slice(-10);
    const username = `${config.usernamePrefix}${runSuffix}${String(index).padStart(3, '0')}`;
    if (username.length > 30) {
        throw new Error('Generated patient username exceeds the 30-character Auth limit');
    }
    return username;
}

function gmailAddress(index, runId) {
    const [localPart] = config.gmailBase.split('@');
    const runSuffix = runId.replace(/[^A-Za-z0-9]/g, '').slice(-8);
    const alias = `k6${runSuffix}${String(index).padStart(3, '0')}`;
    if (localPart.length + alias.length + 1 > 64) {
        throw new Error('Generated Gmail alias exceeds the local-part length limit');
    }
    return `${localPart}+${alias}@gmail.com`;
}

function cedulaFor(index, runId) {
    const digits = runId.replace(/\D/g, '');
    const seed = digits ? Number(digits) : Date.now();
    const sequence = ((seed % 900000) + index) % 900000;
    const firstNine = `010${String(sequence).padStart(6, '0')}`;
    let sum = 0;
    for (let position = 1; position <= 9; position += 1) {
        const digit = Number(firstNine[position - 1]);
        const weighted = digit * (position % 2 === 1 ? 2 : 1);
        sum += weighted > 9 ? weighted - 9 : weighted;
    }
    return `${firstNine}${(10 - (sum % 10)) % 10}`;
}

export function profilePayload(index, runId) {
    return {
        fullName: 'Paciente de prueba',
        identificationNumber: cedulaFor(index, runId),
        birthDate: '1990-01-01',
        mobileNumber: '0900000000',
        contactEmail: gmailAddress(index, runId),
        address: `Prueba de carga ${index}`,
    };
}

export function requestParams(session) {
    return {
        headers: {
            'X-Session-Request': '1',
            'Content-Type': 'application/json',
            Accept: 'application/json',
        },
        cookies: { foraf_session: { value: session, replace: true } },
        timeout: '30s',
    };
}

export function preparePatients(count) {
    validateConfiguration();
    const accounts = [];
    for (let index = 1; index <= count; index += 1) {
        const username = usernameFor(index, config.runId);
        const registration = http.post(
            `${config.authBaseUrl}/api/auth/patients/registration`,
            JSON.stringify({
                username,
                password: config.password,
                passwordConfirmation: config.password,
            }),
            { headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1' }, timeout: '30s' },
        );
        if (registration.status !== 201 && registration.status !== 409) {
            throw new Error(`Patient account setup failed with HTTP ${registration.status}`);
        }

        const login = http.post(
            `${config.authBaseUrl}/api/auth/patients/login`,
            JSON.stringify({ username, password: config.password }),
            { headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1' }, timeout: '30s' },
        );
        if (login.status !== 200) {
            throw new Error(`Patient login setup failed with HTTP ${login.status}`);
        }
        const session = login.cookies.foraf_session?.[0]?.value;
        if (!session) {
            throw new Error('Patient login setup returned no session cookie');
        }

        const existingProfile = http.get(
            `${config.patientsBaseUrl}/api/patients/me`,
            requestParams(session),
        );
        if (existingProfile.status === 200) {
            throw new Error('Generated account already has a profile; use a new PATIENTS_LOAD_RUN_ID');
        }
        if (existingProfile.status !== 404) {
            throw new Error(`Patient profile preflight failed with HTTP ${existingProfile.status}`);
        }
        accounts.push({ index, session });
    }
    return { accounts, runId: config.runId };
}

export function responseJson(response) {
    try {
        return response.json();
    } catch (error) {
        return null;
    }
}
