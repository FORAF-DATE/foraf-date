import { check, sleep } from 'k6';
import http from 'k6/http';
import { Rate, Trend } from 'k6/metrics';
import {
    authorized,
    catalogUrl,
    config,
    deactivateServices,
    prepareServices,
    responseJson,
    serviceBody,
} from './common.js';

const readDuration = new Trend('srvc_catalog_read_duration', true);
const updateDuration = new Trend('srvc_service_update_duration', true);
const coldDuration = new Trend('srvc_compatibility_cold_duration', true);
const hotDuration = new Trend('srvc_compatibility_hot_duration', true);
const readFailures = new Rate('srvc_catalog_read_failures');
const updateFailures = new Rate('srvc_service_update_failures');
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
        srvc_service_update_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_compatibility_cold_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_compatibility_hot_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_catalog_read_failures: [`rate<=${config.errorRateThreshold}`],
        srvc_service_update_failures: [`rate<=${config.errorRateThreshold}`],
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
    publicRead(`/api/v1/services/${service.id}`, 'service retrieved', false);
    publicRead('/api/v1/specialties', 'specialties listed', true);

    // A real change (the service is not rewritten when nothing differs): it evicts the compatibility cache entries of this virtual user's service.
    const duration = 30 + (__ITER % 2) + 1;
    const update = http.put(
        catalogUrl(`/api/v1/services/${service.id}`),
        serviceBody(service.code, service.name, duration),
        authorized(data.adminToken),
    );
    const updateBody = responseJson(update);
    const updateOk = update.status === 200 && updateBody && Number(updateBody.durationMinutes) === duration;
    updateDuration.add(update.timings.duration);
    updateFailures.add(!updateOk);
    check(update, { 'service updated': () => updateOk });

    // The first read after the eviction goes to MS-MedicalProfessionals (cold); the second is served from Redis (hot).
    compatibilityRead(service, data.ophthalmologistToken, coldDuration, coldFailures, 'compatible specialists (cold)');
    compatibilityRead(service, data.ophthalmologistToken, hotDuration, hotFailures, 'compatible specialists (hot)');

    sleep(1);
}

export function teardown(data) {
    deactivateServices(data);
}

export function handleSummary(data) {
    const summary = {
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        runId: config.runId,
        virtualUsers: config.maxVus,
        metrics: {
            catalogReadDuration: data.metrics.srvc_catalog_read_duration.values,
            catalogReadFailures: data.metrics.srvc_catalog_read_failures.values,
            serviceUpdateDuration: data.metrics.srvc_service_update_duration.values,
            serviceUpdateFailures: data.metrics.srvc_service_update_failures.values,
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
