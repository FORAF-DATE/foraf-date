import { check, sleep } from 'k6';
import grpc from 'k6/net/grpc';
import { Rate, Trend } from 'k6/metrics';
import { config, deactivateSpecialist, prepareServices } from './common.js';

const validationDuration = new Trend('srvc_grpc_validation_duration', true);
const validationFailures = new Rate('srvc_grpc_validation_failures');

// The contract other microservices use; compose.yml mounts it from the service sources.
const client = new grpc.Client();
client.load(['/protos'], 'catalog_validation.proto');

export const options = {
    scenarios: {
        srvc_grpc_validation: {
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
        srvc_grpc_validation_duration: [`p(95)<${config.p95ThresholdMs}`],
        srvc_grpc_validation_failures: [`rate<=${config.errorRateThreshold}`],
    },
};

export function setup() {
    return prepareServices(config.maxVus);
}

let connected = false;

export default function (data) {
    if (!connected) {
        client.connect(config.grpcAddress, { plaintext: true });
        connected = true;
    }
    const started = Date.now();
    const response = client.invoke(
        'ophthalmology.catalog.v1.CatalogValidationService/ValidateServiceAndSpecialist',
        { serviceId: data.services[(__VU - 1) % data.services.length].id, specialistId: data.specialistId },
        { metadata: { authorization: `Bearer ${data.adminToken}` } },
    );
    const ok = response.status === grpc.StatusOK && response.message.valid === true;
    validationDuration.add(Date.now() - started);
    validationFailures.add(!ok);
    check(response, { 'srvc gRPC validation accepted': () => ok });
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
            grpcValidationDuration: data.metrics.srvc_grpc_validation_duration.values,
            grpcValidationFailures: data.metrics.srvc_grpc_validation_failures.values,
        },
    };
    return {
        '/results/srvc-grpc-summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-Service-Catalog gRPC load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
