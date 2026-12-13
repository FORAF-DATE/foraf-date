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
const priceDuration = new Trend('srvc_price_read_duration', true);
const priceFailures = new Rate('srvc_price_read_failures');
const specialistServicesDuration = new Trend('srvc_specialist_services_duration', true);
const specialistServicesFailures = new Rate('srvc_specialist_services_failures');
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
        srvc_price_read_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_price_read_failures: [`rate<=${config.errorRateThreshold}`],
        srvc_specialist_services_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_specialist_services_failures: [`rate<=${config.errorRateThreshold}`],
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

    // The standard consultation price, as reception reads it.
    const price = http.get(catalogUrl('/api/v1/catalog/price'), authorized(data.adminToken));
    const priceOk = price.status === 200 && responseJson(price) !== null;
    priceDuration.add(price.timings.duration);
    priceFailures.add(!priceOk);
    check(price, { 'price retrieved': () => priceOk });

    const offered = http.get(
        catalogUrl(`/api/v1/specialists/${data.specialistId}/services`),
        authorized(data.adminToken),
    );
    const offeredOk = offered.status === 200 && Array.isArray(responseJson(offered));
    specialistServicesDuration.add(offered.timings.duration);
    specialistServicesFailures.add(!offeredOk);
    check(offered, { 'services of the specialist listed': () => offeredOk });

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
    compatibilityRead(service, data.adminToken, coldDuration, coldFailures, 'compatible specialists (cold)');
    compatibilityRead(service, data.adminToken, hotDuration, hotFailures, 'compatible specialists (hot)');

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
            priceReadDuration: data.metrics.srvc_price_read_duration.values,
            priceReadFailures: data.metrics.srvc_price_read_failures.values,
            specialistServicesDuration: data.metrics.srvc_specialist_services_duration.values,
            specialistServicesFailures: data.metrics.srvc_specialist_services_failures.values,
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
