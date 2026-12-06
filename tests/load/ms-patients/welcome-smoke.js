import http from 'k6/http';
import { check } from 'k6';
import { Rate, Trend } from 'k6/metrics';
import {
    assertMode,
    config,
    preparePatients,
    profilePayload,
    requestParams,
    responseJson,
} from './common.js';

const createDuration = new Trend('patients_welcome_smoke_duration', true);
const createFailures = new Rate('patients_welcome_smoke_failures');

export const options = {
    scenarios: {
        one_patient_welcome: {
            executor: 'per-vu-iterations',
            vus: 1,
            iterations: 1,
        },
    },
    thresholds: {
        patients_welcome_smoke_failures: ['rate==0'],
    },
};

export function setup() {
    assertMode('welcome-smoke');
    return preparePatients(1);
}

export default function (data) {
    const account = data.accounts[0];
    const response = http.post(
        `${config.patientsBaseUrl}/api/patients`,
        JSON.stringify(profilePayload(account.index, data.runId)),
        requestParams(account.session),
    );
    const body = responseJson(response);
    const succeeded = response.status === 201 && body && body.welcomeStatus === 'PENDING';
    createDuration.add(response.timings.duration);
    createFailures.add(!succeeded);
    check(response, { 'single profile created and welcome event queued': () => succeeded });
}

export function handleSummary(data) {
    const summary = {
        mode: 'welcome-smoke',
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        runId: config.runId,
        profilesCreated: 1,
        emailDelivery: 'Verify the configured Gmail inbox manually; k6 only confirms profile creation.',
        metrics: {
            createDuration: data.metrics.patients_welcome_smoke_duration.values,
            createFailures: data.metrics.patients_welcome_smoke_failures.values,
        },
    };
    return {
        '/results/summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-Patients welcome smoke result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
