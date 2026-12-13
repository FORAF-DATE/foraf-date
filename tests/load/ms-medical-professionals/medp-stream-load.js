import { check, sleep } from 'k6';
import http from 'k6/http';
import { Rate } from 'k6/metrics';
import { authorized, config, deactivateSpecialists, prepareSpecialists, specialistsUrl } from './common.js';

// k6 has no streaming client: MS-MedicalProfessionals must close the stream soon (MEDP_STREAM_TIMEOUT=3s in the
// load environment) so that each connection returns everything it received while it was open.
const connectFailures = new Rate('medp_stream_connect_failures');
const missedUpdates = new Rate('medp_stream_missed_updates');

const duration = `${parseInt(config.rampDuration, 10) + parseInt(config.steadyDuration, 10)}s`;

export const options = {
    scenarios: {
        medp_stream_followers: { executor: 'constant-vus', vus: config.maxVus * 4, duration, exec: 'follow' },
        medp_stream_publisher: { executor: 'constant-vus', vus: 1, duration, exec: 'publish' },
    },
    thresholds: {
        medp_stream_connect_failures: [`rate<=${config.errorRateThreshold}`],
        medp_stream_missed_updates: [`rate<=${config.errorRateThreshold}`],
    },
};

export function setup() {
    return prepareSpecialists(1);
}

/** Follows the agenda of every specialist, like an open staff screen, until the service closes the stream. */
export function follow(data) {
    const params = authorized(data.adminToken);
    params.headers.Accept = 'text/event-stream';
    params.timeout = '15s';
    const response = http.get(specialistsUrl('/availability-stream'), params);
    const connected = response.status === 200 && String(response.body).includes('connected');
    connectFailures.add(!connected);
    check(response, { 'medp stream opened': () => connected });
    if (connected) {
        const updated = String(response.body).includes('agenda-update');
        missedUpdates.add(!updated);
        check(response, { 'medp stream update received': () => updated });
    } else {
        sleep(1);
    }
}

/** Changes an agenda twice a second, so every open stream has updates to deliver. */
export function publish(data) {
    const response = http.put(
        specialistsUrl(`/${data.specialists[0].id}/schedules`),
        JSON.stringify({ schedules: [{ dayOfWeek: 1, startTime: '08:00', endTime: '12:00' }] }),
        authorized(data.adminToken),
    );
    check(response, { 'medp stream agenda changed': () => response.status === 200 });
    sleep(0.5);
}

export function teardown(data) {
    deactivateSpecialists(data);
}

export function handleSummary(data) {
    const summary = {
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        followers: config.maxVus * 4,
        metrics: {
            connectFailures: data.metrics.medp_stream_connect_failures.values,
            missedUpdates: data.metrics.medp_stream_missed_updates.values,
        },
    };
    return {
        '/results/medp-stream-summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-MedicalProfessionals live stream load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
