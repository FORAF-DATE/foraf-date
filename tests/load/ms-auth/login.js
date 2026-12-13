import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

const BASE_URL = (__ENV.AUTH_LOAD_BASE_URL || 'http://ms-auth:8080').replace(/\/+$/, '');
const PATIENT_USERNAME_PREFIX = __ENV.AUTH_LOAD_PATIENT_USERNAME_PREFIX || 'k6patient';
const PATIENT_PASSWORD = __ENV.AUTH_LOAD_PATIENT_PASSWORD || '';
const PATIENT_ACCOUNT_COUNT = Number(__ENV.AUTH_LOAD_PATIENT_ACCOUNT_COUNT || '5');
const INCLUDE_STAFF_LOGIN = (__ENV.AUTH_LOAD_INCLUDE_STAFF_LOGIN || 'false').toLowerCase() === 'true';
const STAFF_USERNAME = __ENV.AUTH_LOAD_STAFF_USERNAME || '';
const STAFF_PASSWORD = __ENV.AUTH_LOAD_STAFF_PASSWORD || '';
const MAX_VUS = Number(__ENV.AUTH_LOAD_MAX_VUS || '5');
const RAMP_DURATION = __ENV.AUTH_LOAD_RAMP_DURATION || '5s';
const STEADY_DURATION = __ENV.AUTH_LOAD_STEADY_DURATION || '10s';
const P95_THRESHOLD_MS = Number(__ENV.AUTH_LOAD_P95_THRESHOLD_MS || '1000');
const ERROR_RATE_THRESHOLD = Number(__ENV.AUTH_LOAD_ERROR_RATE_THRESHOLD || '0.01');
const CANDIDATE_SHA = __ENV.TEST_CANDIDATE_SHA || 'local';

const loginDuration = new Trend('auth_login_duration', true);
const loginFailureRate = new Rate('auth_login_failure_rate');
const sessionDuration = new Trend('auth_session_duration', true);
const sessionFailureRate = new Rate('auth_session_failure_rate');
const logoutDuration = new Trend('auth_logout_duration', true);
const logoutFailureRate = new Rate('auth_logout_failure_rate');

function requirePositiveInteger(name, value) {
    if (!Number.isInteger(value) || value < 1) {
        throw new Error(`${name} must be a positive integer`);
    }
}

requirePositiveInteger('AUTH_LOAD_PATIENT_ACCOUNT_COUNT', PATIENT_ACCOUNT_COUNT);
requirePositiveInteger('AUTH_LOAD_MAX_VUS', MAX_VUS);
if (PATIENT_ACCOUNT_COUNT < MAX_VUS) {
    throw new Error('AUTH_LOAD_PATIENT_ACCOUNT_COUNT must be at least AUTH_LOAD_MAX_VUS');
}
if (!PATIENT_PASSWORD || PATIENT_PASSWORD.length < 15 || PATIENT_PASSWORD.length > 128) {
    throw new Error('AUTH_LOAD_PATIENT_PASSWORD must contain 15 to 128 characters');
}
if (`${PATIENT_USERNAME_PREFIX}${PATIENT_ACCOUNT_COUNT}`.length > 30) {
    throw new Error('AUTH_LOAD_PATIENT_USERNAME_PREFIX creates usernames longer than 30 characters');
}
if (!Number.isFinite(P95_THRESHOLD_MS) || P95_THRESHOLD_MS <= 0) {
    throw new Error('AUTH_LOAD_P95_THRESHOLD_MS must be greater than zero');
}
if (!Number.isFinite(ERROR_RATE_THRESHOLD)
        || ERROR_RATE_THRESHOLD <= 0
        || ERROR_RATE_THRESHOLD >= 1) {
    throw new Error('AUTH_LOAD_ERROR_RATE_THRESHOLD must be greater than 0 and less than 1');
}
if (INCLUDE_STAFF_LOGIN && (!STAFF_USERNAME || !STAFF_PASSWORD)) {
    throw new Error('AUTH_LOAD_STAFF_USERNAME and AUTH_LOAD_STAFF_PASSWORD are required when staff login is enabled');
}

function loginScenario() {
    return {
        executor: 'ramping-vus',
        startVUs: 0,
        stages: [
            { duration: RAMP_DURATION, target: MAX_VUS },
            { duration: STEADY_DURATION, target: MAX_VUS },
            { duration: '5s', target: 0 },
        ],
        gracefulRampDown: '5s',
    };
}

const scenarios = {
    patient_login: {
        ...loginScenario(),
        exec: 'patientLogin',
    },
};

if (INCLUDE_STAFF_LOGIN) {
    scenarios.staff_login = {
        ...loginScenario(),
        exec: 'staffLogin',
    };
}

export const options = {
    scenarios,
    thresholds: {
        auth_login_duration: [`p(95)<${P95_THRESHOLD_MS}`],
        auth_login_failure_rate: [`rate<${ERROR_RATE_THRESHOLD}`],
        auth_session_duration: [`p(95)<${P95_THRESHOLD_MS}`],
        auth_session_failure_rate: [`rate<${ERROR_RATE_THRESHOLD}`],
        auth_logout_duration: [`p(95)<${P95_THRESHOLD_MS}`],
        auth_logout_failure_rate: [`rate<${ERROR_RATE_THRESHOLD}`],
    },
};

const jsonHeaders = { headers: { 'Content-Type': 'application/json', 'X-Session-Request': '1' } };

function patientUsername(index) {
    return `${PATIENT_USERNAME_PREFIX}${index + 1}`;
}

export function setup() {
    const patients = [];

    for (let index = 0; index < PATIENT_ACCOUNT_COUNT; index += 1) {
        const username = patientUsername(index);
        const registration = http.post(
            `${BASE_URL}/api/auth/patients/registration`,
            JSON.stringify({
                username,
                password: PATIENT_PASSWORD,
                passwordConfirmation: PATIENT_PASSWORD,
            }),
            {
                ...jsonHeaders,
                tags: { phase: 'setup', endpoint: 'patient-registration' },
            },
        );

        if (registration.status === 201) {
            patients.push({ username, password: PATIENT_PASSWORD });
            continue;
        }

        if (registration.status !== 409) {
            throw new Error(`Could not prepare patient account ${username}: HTTP ${registration.status}`);
        }

        const existingAccount = http.post(
            `${BASE_URL}/api/auth/patients/login`,
            JSON.stringify({ username, password: PATIENT_PASSWORD }),
            {
                ...jsonHeaders,
                tags: { phase: 'setup', endpoint: 'patient-login-preflight' },
            },
        );
        if (existingAccount.status !== 200) {
            throw new Error(`Patient account ${username} already exists but its credentials do not work`);
        }
        patients.push({ username, password: PATIENT_PASSWORD });
    }

    if (INCLUDE_STAFF_LOGIN) {
        const staffPreflight = http.post(
            `${BASE_URL}/api/auth/staff/login`,
            JSON.stringify({ username: STAFF_USERNAME, password: STAFF_PASSWORD }),
            {
                ...jsonHeaders,
                tags: { phase: 'setup', endpoint: 'staff-login-preflight' },
            },
        );
        if (staffPreflight.status !== 200) {
            throw new Error(`Staff account ${STAFF_USERNAME} could not sign in: HTTP ${staffPreflight.status}`);
        }
    }

    return { patients };
}

function recordLogin(response, endpoint) {
    const succeeded = response.status === 200 && Boolean(response.cookies.foraf_session?.[0]?.value);
    loginDuration.add(response.timings.duration, { endpoint });
    loginFailureRate.add(!succeeded, { endpoint });
    check(response, {
        [`${endpoint} login sets a session cookie`]: () => succeeded,
    });

    if (!succeeded) {
        console.error(`${endpoint} login failed with HTTP ${response.status}`);
    }
}

/** Uses the session the login left in the cookie jar, as a client does, and then closes it. */
function useAndCloseSession() {
    const session = http.get(`${BASE_URL}/api/auth/patients/me`, { tags: { phase: 'load', endpoint: 'patient-session' } });
    const sessionOk = session.status === 200;
    sessionDuration.add(session.timings.duration);
    sessionFailureRate.add(!sessionOk);
    check(session, { 'session accepted': () => sessionOk });

    const logout = http.post(`${BASE_URL}/api/auth/logout`, null, {
        ...jsonHeaders,
        tags: { phase: 'load', endpoint: 'logout' },
    });
    const logoutOk = logout.status === 204;
    logoutDuration.add(logout.timings.duration);
    logoutFailureRate.add(!logoutOk);
    check(logout, { 'session closed': () => logoutOk });
}

export function patientLogin(data) {
    const account = data.patients[(__VU - 1) % data.patients.length];
    const response = http.post(
        `${BASE_URL}/api/auth/patients/login`,
        JSON.stringify(account),
        {
            ...jsonHeaders,
            tags: { phase: 'load', endpoint: 'patient-login' },
        },
    );
    recordLogin(response, 'patient');
    useAndCloseSession();
    sleep(1);
}

export function staffLogin() {
    const response = http.post(
        `${BASE_URL}/api/auth/staff/login`,
        JSON.stringify({ username: STAFF_USERNAME, password: STAFF_PASSWORD }),
        {
            ...jsonHeaders,
            tags: { phase: 'load', endpoint: 'staff-login' },
        },
    );
    recordLogin(response, 'staff');
    sleep(1);
}

export function handleSummary(data) {
    const latencyMetric = data.metrics.auth_login_duration;
    const failureMetric = data.metrics.auth_login_failure_rate;
    const loginP95 = latencyMetric && latencyMetric.values
        ? latencyMetric.values['p(95)']
        : null;
    const loginFailureRate = failureMetric && failureMetric.values
        ? failureMetric.values.rate
        : null;
    const report = {
        candidateSha: CANDIDATE_SHA,
        baseUrl: BASE_URL,
        generatedAt: new Date().toISOString(),
        maxVusPerEndpoint: MAX_VUS,
        patientAccountCount: PATIENT_ACCOUNT_COUNT,
        staffLoginEnabled: INCLUDE_STAFF_LOGIN,
        thresholds: {
            loginP95Milliseconds: P95_THRESHOLD_MS,
            loginFailureRate: ERROR_RATE_THRESHOLD,
        },
        results: {
            loginP95Milliseconds: loginP95,
            loginFailureRate,
            sessionDuration: data.metrics.auth_session_duration?.values ?? null,
            sessionFailures: data.metrics.auth_session_failure_rate?.values ?? null,
            logoutDuration: data.metrics.auth_logout_duration?.values ?? null,
            logoutFailures: data.metrics.auth_logout_failure_rate?.values ?? null,
        },
    };
    const p95Result = Number.isFinite(loginP95) ? `${loginP95.toFixed(2)} ms` : 'unavailable';
    const errorResult = Number.isFinite(loginFailureRate)
        ? `${(loginFailureRate * 100).toFixed(2)}%`
        : 'unavailable';
    const summary = [
        'MS-Auth login load test',
        `Candidate: ${CANDIDATE_SHA}`,
        `Base URL: ${BASE_URL}`,
        `Max VUs per endpoint: ${MAX_VUS}`,
        `Login p95: ${p95Result} (threshold: ${P95_THRESHOLD_MS} ms)`,
        `Login failure rate: ${errorResult} (threshold: ${(ERROR_RATE_THRESHOLD * 100).toFixed(2)}%)`,
    ].join('\n');

    return {
        '/results/summary.json': JSON.stringify(report, null, 2),
        stdout: `${summary}\n`,
    };
}
