import { check, sleep } from 'k6';
import http from 'k6/http';
import { Rate, Trend } from 'k6/metrics';
import {
    assertMode,
    config,
    preparePatients,
    profilePayload,
    requestParams,
    responseJson,
} from './common.js';

const createDuration = new Trend('patients_profile_create_duration', true);
const readDuration = new Trend('patients_profile_read_duration', true);
const updateDuration = new Trend('patients_profile_update_duration', true);
const createFailures = new Rate('patients_profile_create_failures');
const readFailures = new Rate('patients_profile_read_failures');
const updateFailures = new Rate('patients_profile_update_failures');

export const options = {
    scenarios: {
        patient_profiles: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: config.rampDuration, target: config.maxVus },
                { duration: config.steadyDuration, target: config.maxVus },
                { duration: '5s', target: 0 },
            ],
        },
    },
    thresholds: {
        patients_profile_create_duration: [`p(95)<${config.p95ThresholdMs}`],
        patients_profile_read_duration: [`p(95)<${config.p95ThresholdMs}`],
        patients_profile_update_duration: [`p(95)<${config.p95ThresholdMs}`],
        patients_profile_create_failures: [`rate<=${config.errorRateThreshold}`],
        patients_profile_read_failures: [`rate<=${config.errorRateThreshold}`],
        patients_profile_update_failures: [`rate<=${config.errorRateThreshold}`],
    },
};

export function setup() {
    assertMode('load');
    return preparePatients(config.maxVus);
}

let profileCreated = false;

export default function (data) {
    const account = data.accounts[__VU - 1];
    if (!account) {
        throw new Error('No prepared patient account for this virtual user');
    }

    if (__ITER === 0) {
        const payload = profilePayload(account.index, data.runId);
        const response = httpPostProfile(account.session, payload);
        const body = responseJson(response);
        const succeeded = response.status === 201 && body && body.welcomeStatus === 'PENDING';
        createDuration.add(response.timings.duration);
        createFailures.add(!succeeded);
        check(response, { 'profile created and welcome event queued': () => succeeded });
        profileCreated = succeeded;
    }

    if (profileCreated) {
        const read = http.get(`${config.patientsBaseUrl}/api/patients/me`, requestParams(account.session));
        const readBody = responseJson(read);
        const readSucceeded = read.status === 200 && readBody && readBody.identificationNumber;
        readDuration.add(read.timings.duration);
        readFailures.add(!readSucceeded);
        check(read, { 'profile read': () => readSucceeded });

        const payload = {
            mobileNumber: `09${String(10000000 + (__ITER % 90000000)).padStart(8, '0')}`,
            address: `Prueba de carga ${account.index} edicion ${__ITER + 1}`,
        };
        const update = http.patch(
            `${config.patientsBaseUrl}/api/patients/me`,
            JSON.stringify(payload),
            requestParams(account.session),
        );
        const updateBody = responseJson(update);
        const updateSucceeded = update.status === 200
            && updateBody
            && updateBody.mobileNumber === payload.mobileNumber
            && updateBody.address === payload.address;
        updateDuration.add(update.timings.duration);
        updateFailures.add(!updateSucceeded);
        check(update, { 'profile updated': () => updateSucceeded });
    }

    sleep(1);
}

function httpPostProfile(token, payload) {
    return http.post(
        `${config.patientsBaseUrl}/api/patients`,
        JSON.stringify(payload),
        requestParams(token),
    );
}

export function handleSummary(data) {
    const summary = {
        mode: 'load',
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        runId: config.runId,
        virtualUsers: config.maxVus,
        metrics: {
            createDuration: data.metrics.patients_profile_create_duration.values,
            createFailures: data.metrics.patients_profile_create_failures.values,
            readDuration: data.metrics.patients_profile_read_duration.values,
            readFailures: data.metrics.patients_profile_read_failures.values,
            updateDuration: data.metrics.patients_profile_update_duration.values,
            updateFailures: data.metrics.patients_profile_update_failures.values,
        },
    };
    return {
        '/results/summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-Patients k6 load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
