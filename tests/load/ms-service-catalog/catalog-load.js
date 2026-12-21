import { check, sleep } from 'k6';
import http from 'k6/http';
import { Rate, Trend } from 'k6/metrics';
import {
    authorized,
    catalogUrl,
    config,
    deactivateSpecialist,
    prepareServices,
    responseJson,
} from './common.js';

const readDuration = new Trend('srvc_catalog_read_duration', true);
const priceDuration = new Trend('srvc_price_read_duration', true);
const priceFailures = new Rate('srvc_price_read_failures');
const statusDuration = new Trend('srvc_service_status_duration', true);
const coldDuration = new Trend('srvc_compatibility_cold_duration', true);
const hotDuration = new Trend('srvc_compatibility_hot_duration', true);
const readFailures = new Rate('srvc_catalog_read_failures');
const statusFailures = new Rate('srvc_service_status_failures');
const coldFailures = new Rate('srvc_compatibility_cold_failures');
const hotFailures = new Rate('srvc_compatibility_hot_failures');

export const options = {
    scenarios: {
        catalog_traffic: {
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
        srvc_catalog_read_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_price_read_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_price_read_failures: [`rate<=${config.errorRateThreshold}`],
        srvc_service_status_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_compatibility_cold_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_compatibility_hot_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_catalog_read_failures: [`rate<=${config.errorRateThreshold}`],
        srvc_service_status_failures: [`rate<=${config.errorRateThreshold}`],
        srvc_compatibility_cold_failures: [`rate<=${config.errorRateThreshold}`],
        srvc_compatibility_hot_failures: [`rate<=${config.errorRateThreshold}`],
    },
};

export function setup() {
    return prepareServices(config.maxVus);
}

function publicRead(path, name, isArray) {
    const response = http.get(catalogUrl(path), authorized(null));
    const body = responseJson(response);
    const ok = response.status === 200 && (isArray ? Array.isArray(body) : body !== null);
    readDuration.add(response.timings.duration);
    readFailures.add(!ok);
    check(response, { [name]: () => ok });
}

function compatibilityRead(service, token, duration, failures, name) {
    const response = http.get(catalogUrl(`/api/v1/services/${service.id}/specialists`), authorized(token));
    const body = responseJson(response);
    const ok = response.status === 200 && Array.isArray(body);
    duration.add(response.timings.duration);
    failures.add(!ok);
    check(response, { [name]: () => ok });
}

export default function (data) {
    const service = data.services[__VU - 1];
    if (!service) {
        throw new Error('No prepared service for this virtual user');
    }

    // Public catalog reads, as an anonymous patient browsing the catalog.
    publicRead('/api/v1/services', 'services listed', true);
    publicRead('/api/v1/specialties', 'specialties listed', true);

    // The standard consultation price, as reception reads it.
    const price = http.get(catalogUrl('/api/v1/catalog/price'), authorized(data.adminToken));
    const priceOk = price.status === 200 && responseJson(price) !== null;
    priceDuration.add(price.timings.duration);
    priceFailures.add(!priceOk);
    check(price, { 'price retrieved': () => priceOk });

    // A real change of state (deactivate, then activate again): it evicts the compatibility cache entry of this virtual user's service.
    for (const active of [false, true]) {
        const change = http.patch(
            catalogUrl(`/api/v1/services/${service.id}/status`),
            JSON.stringify({ active }),
            authorized(data.adminToken),
        );
        const changeBody = responseJson(change);
        const changeOk = change.status === 200 && changeBody && changeBody.active === active;
        statusDuration.add(change.timings.duration);
        statusFailures.add(!changeOk);
        check(change, { 'service status changed': () => changeOk });
    }

    // The first read after the eviction goes to MS-MedicalProfessionals (cold); the second is served from Redis (hot).
    compatibilityRead(service, data.adminToken, coldDuration, coldFailures, 'compatible specialists (cold)');
    compatibilityRead(service, data.adminToken, hotDuration, hotFailures, 'compatible specialists (hot)');

    sleep(1);
}

export function teardown(data) {
    deactivateSpecialist(data);
}

export function handleSummary(data) {
    const summary = {
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        runId: config.runId,
        virtualUsers: config.maxVus,
        metrics: {
            catalogReadDuration: data.metrics.srvc_catalog_read_duration.values,
            catalogReadFailures: data.metrics.srvc_catalog_read_failures.values,
            priceReadDuration: data.metrics.srvc_price_read_duration.values,
            priceReadFailures: data.metrics.srvc_price_read_failures.values,
            serviceStatusDuration: data.metrics.srvc_service_status_duration.values,
            serviceStatusFailures: data.metrics.srvc_service_status_failures.values,
            compatibilityColdDuration: data.metrics.srvc_compatibility_cold_duration.values,
            compatibilityColdFailures: data.metrics.srvc_compatibility_cold_failures.values,
            compatibilityHotDuration: data.metrics.srvc_compatibility_hot_duration.values,
            compatibilityHotFailures: data.metrics.srvc_compatibility_hot_failures.values,
        },
    };
    return {
        '/results/summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-Service-Catalog k6 load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
