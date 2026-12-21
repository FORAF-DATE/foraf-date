import { check, sleep } from 'k6';
import http from 'k6/http';
import { Rate } from 'k6/metrics';
import { authorized, catalogUrl, config, deactivateSpecialist, prepareServices, responseJson } from './common.js';

// k6 has no streaming client: MS-Service-Catalog must close the stream soon (SRVC_STREAM_TIMEOUT=3s in the load
// environment) so that each connection returns everything it received while it was open.
const connectFailures = new Rate('srvc_price_stream_connect_failures');
const missedUpdates = new Rate('srvc_price_stream_missed_updates');

const duration = `${parseInt(config.rampDuration, 10) + parseInt(config.steadyDuration, 10)}s`;

export const options = {
    scenarios: {
        srvc_price_stream_followers: { executor: 'constant-vus', vus: config.maxVus * 4, duration, exec: 'follow' },
        srvc_price_stream_publisher: { executor: 'constant-vus', vus: 1, duration, exec: 'publish' },
    },
    thresholds: {
        srvc_price_stream_connect_failures: [`rate<=${config.errorRateThreshold}`],
        srvc_price_stream_missed_updates: [`rate<=${config.errorRateThreshold}`],
    },
};

export function setup() {
    const data = prepareServices(0);
    const price = responseJson(http.get(catalogUrl('/api/v1/catalog/price'), authorized(data.adminToken)));
    return { ...data, originalPrice: price.price };
}

/** Follows the price like an open staff screen, until the service closes the stream. */
export function follow(data) {
    const params = authorized(data.adminToken);
    params.headers.Accept = 'text/event-stream';
    params.timeout = '15s';
    const response = http.get(catalogUrl('/api/v1/catalog/price/stream'), params);
    const connected = response.status === 200 && String(response.body).includes('connected');
    connectFailures.add(!connected);
    check(response, { 'srvc price stream opened': () => connected });
    if (connected) {
        const updated = String(response.body).includes('price-update');
        missedUpdates.add(!updated);
        check(response, { 'srvc price stream update received': () => updated });
    } else {
        sleep(1);
    }
}

function changePrice(data, price) {
    return http.put(catalogUrl('/api/v1/catalog/price'), JSON.stringify({ price }), authorized(data.adminToken));
}

/** Changes the price twice a second (two values, so every change is real), so every open stream has updates. */
export function publish(data) {
    const response = changePrice(data, 20 + (__ITER % 2));
    check(response, { 'srvc price changed': () => response.status === 200 });
    sleep(0.5);
}

export function teardown(data) {
    changePrice(data, data.originalPrice);
    deactivateSpecialist(data);
}

export function handleSummary(data) {
    const summary = {
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        followers: config.maxVus * 4,
        metrics: {
            connectFailures: data.metrics.srvc_price_stream_connect_failures.values,
            missedUpdates: data.metrics.srvc_price_stream_missed_updates.values,
        },
    };
    return {
        '/results/srvc-price-stream-summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-Service-Catalog price stream load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
