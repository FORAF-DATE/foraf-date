import { check, sleep } from 'k6';
import http from 'k6/http';
import { Rate, Trend } from 'k6/metrics';
import {
    authorized,
    config,
    deactivateSpecialists,
    prepareSpecialists,
    responseJson,
    slotsEnabled,
    specialistsUrl,
} from './common.js';

const directoryDuration = new Trend('medp_directory_duration', true);
const detailDuration = new Trend('medp_specialist_detail_duration', true);
const detailFailures = new Rate('medp_specialist_detail_failures');
const ownProfileDuration = new Trend('medp_own_profile_duration', true);
const ownProfileFailures = new Rate('medp_own_profile_failures');
const scheduleDuration = new Trend('medp_schedule_replace_duration', true);
const blockCreateDuration = new Trend('medp_block_create_duration', true);
const blockReleaseDuration = new Trend('medp_block_release_duration', true);
const directoryFailures = new Rate('medp_directory_failures');
const scheduleFailures = new Rate('medp_schedule_replace_failures');
const blockCreateFailures = new Rate('medp_block_create_failures');
const blockReleaseFailures = new Rate('medp_block_release_failures');
const slotsColdDuration = new Trend('medp_slots_cold_duration', true);
const slotsHotDuration = new Trend('medp_slots_hot_duration', true);
const slotsColdFailures = new Rate('medp_slots_cold_failures');
const slotsHotFailures = new Rate('medp_slots_hot_failures');

const WEEKLY_SCHEDULE = JSON.stringify({
    schedules: [
        { dayOfWeek: 1, startTime: '08:00', endTime: '12:00' },
        { dayOfWeek: 1, startTime: '13:00', endTime: '15:00' },
        { dayOfWeek: 3, startTime: '09:00', endTime: '12:00' },
    ],
});

const BLOCKS_START = Date.UTC(2035, 0, 1);
const HOUR_MS = 3600 * 1000;

// Slot queries cover the next two weeks of the clinic calendar.
const SLOTS_FROM = new Date().toISOString().slice(0, 10);
const SLOTS_TO = new Date(Date.now() + 13 * 24 * HOUR_MS).toISOString().slice(0, 10);

export const options = {
    scenarios: {
        specialist_agenda: {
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
        medp_directory_duration: [`p(95)<${config.p95ThresholdMs}`],
        medp_specialist_detail_duration: [`p(95)<${config.p95ThresholdMs}`],
        medp_specialist_detail_failures: [`rate<=${config.errorRateThreshold}`],
        medp_own_profile_duration: [`p(95)<${config.p95ThresholdMs}`],
        medp_own_profile_failures: [`rate<=${config.errorRateThreshold}`],
        medp_schedule_replace_duration: [`p(95)<${config.p95ThresholdMs}`],
        medp_block_create_duration: [`p(95)<${config.p95ThresholdMs}`],
        medp_block_release_duration: [`p(95)<${config.p95ThresholdMs}`],
        medp_directory_failures: [`rate<=${config.errorRateThreshold}`],
        medp_schedule_replace_failures: [`rate<=${config.errorRateThreshold}`],
        medp_block_create_failures: [`rate<=${config.errorRateThreshold}`],
        medp_block_release_failures: [`rate<=${config.errorRateThreshold}`],
        ...(slotsEnabled ? {
            medp_slots_cold_duration: [`p(95)<${config.p95ThresholdMs}`],
            medp_slots_hot_duration: [`p(95)<${config.p95ThresholdMs}`],
            medp_slots_cold_failures: [`rate<=${config.errorRateThreshold}`],
            medp_slots_hot_failures: [`rate<=${config.errorRateThreshold}`],
        } : {}),
    },
};

/**
 * Queries the slots of the virtual user's specialist as an administrator, because an ophthalmologist only reads their
 * own agenda, and records the latency in the given metrics.
 */
function queryAvailableSlots(data, specialist, duration, failures, name) {
    const response = http.get(
        specialistsUrl(`/${specialist.id}/available-slots?serviceId=${data.service.id}&from=${SLOTS_FROM}&to=${SLOTS_TO}`),
        authorized(data.adminToken),
    );
    const body = responseJson(response);
    const ok = response.status === 200 && body && Array.isArray(body.slots);
    duration.add(response.timings.duration);
    failures.add(!ok);
    check(response, { [name]: () => ok });
}

export function setup() {
    return prepareSpecialists(config.maxVus);
}

export default function (data) {
    const specialist = data.specialists[__VU - 1];
    if (!specialist) {
        throw new Error('No prepared specialist for this virtual user');
    }

    // Directory read as an administrator (an ophthalmologist only sees their own profile), filtered by specialty.
    const list = http.get(
        specialistsUrl(`?specialtyId=${config.specialtyId}&status=ACTIVE`),
        authorized(data.adminToken),
    );
    const listBody = responseJson(list);
    const listOk = list.status === 200 && Array.isArray(listBody);
    directoryDuration.add(list.timings.duration);
    directoryFailures.add(!listOk);
    check(list, { 'directory listed': () => listOk });

    // One specialist, and the profile the ophthalmologist opens when entering the application.
    const detail = http.get(specialistsUrl(`/${specialist.id}`), authorized(data.adminToken));
    const detailBody = responseJson(detail);
    const detailOk = detail.status === 200 && detailBody && detailBody.id === specialist.id;
    detailDuration.add(detail.timings.duration);
    detailFailures.add(!detailOk);
    check(detail, { 'specialist retrieved': () => detailOk });

    const own = http.get(specialistsUrl('/me'), authorized(data.ophthalmologistToken));
    const ownBody = responseJson(own);
    const ownOk = own.status === 200 && ownBody && Boolean(ownBody.id);
    ownProfileDuration.add(own.timings.duration);
    ownProfileFailures.add(!ownOk);
    check(own, { 'own profile retrieved': () => ownOk });

    // Weekly schedule replacement.
    const schedule = http.put(
        specialistsUrl(`/${specialist.id}/schedules`),
        WEEKLY_SCHEDULE,
        authorized(data.adminToken),
    );
    const scheduleBody = responseJson(schedule);
    const scheduleOk = schedule.status === 200 && scheduleBody && scheduleBody.schedules.length === 3;
    scheduleDuration.add(schedule.timings.duration);
    scheduleFailures.add(!scheduleOk);
    check(schedule, { 'weekly schedule replaced': () => scheduleOk });

    // The schedule replacement evicted the cached slots, so the first query is cold (it asks the catalog)
    // and the second is served from Redis.
    if (slotsEnabled) {
        queryAvailableSlots(data, specialist, slotsColdDuration, slotsColdFailures, 'available slots (cold)');
        queryAvailableSlots(data, specialist, slotsHotDuration, slotsHotFailures, 'available slots (hot)');
    }

    // Block creation in a window unique to this specialist and iteration, followed by its release.
    // Blocks must fall in working hours: 08:00 to 09:00 of the clinic, one weekday per iteration.
    const day = Math.floor(__ITER / 5) * 7 + (__ITER % 5);
    const startAt = new Date(BLOCKS_START + (day * 24 + 13) * HOUR_MS).toISOString();
    const endAt = new Date(BLOCKS_START + (day * 24 + 14) * HOUR_MS).toISOString();
    const created = http.post(
        specialistsUrl(`/${specialist.id}/blocks`),
        JSON.stringify({ startAt, endAt, blockType: 'OTHER', reason: 'k6 load test' }),
        authorized(data.adminToken),
    );
    const createdBody = responseJson(created);
    const createdOk = created.status === 201 && createdBody && createdBody.status === 'ACTIVE';
    blockCreateDuration.add(created.timings.duration);
    blockCreateFailures.add(!createdOk);
    check(created, { 'block created': () => createdOk });

    if (createdOk) {
        const released = http.del(
            specialistsUrl(`/${specialist.id}/blocks/${createdBody.id}`),
            null,
            authorized(data.adminToken),
        );
        const releasedBody = responseJson(released);
        const releasedOk = released.status === 200 && releasedBody && releasedBody.status === 'RELEASED';
        blockReleaseDuration.add(released.timings.duration);
        blockReleaseFailures.add(!releasedOk);
        check(released, { 'block released': () => releasedOk });
    }

    sleep(1);
}

export function teardown(data) {
    deactivateSpecialists(data);
}

export function handleSummary(data) {
    const summary = {
        candidateSha: __ENV.TEST_CANDIDATE_SHA || 'local',
        runId: config.runId,
        virtualUsers: config.maxVus,
        metrics: {
            directoryDuration: data.metrics.medp_directory_duration.values,
            directoryFailures: data.metrics.medp_directory_failures.values,
            specialistDetailDuration: data.metrics.medp_specialist_detail_duration.values,
            specialistDetailFailures: data.metrics.medp_specialist_detail_failures.values,
            ownProfileDuration: data.metrics.medp_own_profile_duration.values,
            ownProfileFailures: data.metrics.medp_own_profile_failures.values,
            scheduleReplaceDuration: data.metrics.medp_schedule_replace_duration.values,
            scheduleReplaceFailures: data.metrics.medp_schedule_replace_failures.values,
            blockCreateDuration: data.metrics.medp_block_create_duration.values,
            blockCreateFailures: data.metrics.medp_block_create_failures.values,
            blockReleaseDuration: data.metrics.medp_block_release_duration.values,
            blockReleaseFailures: data.metrics.medp_block_release_failures.values,
            ...(slotsEnabled ? {
                slotsColdDuration: data.metrics.medp_slots_cold_duration.values,
                slotsColdFailures: data.metrics.medp_slots_cold_failures.values,
                slotsHotDuration: data.metrics.medp_slots_hot_duration.values,
                slotsHotFailures: data.metrics.medp_slots_hot_failures.values,
            } : {}),
        },
    };
    return {
        '/results/summary.json': JSON.stringify(summary, null, 2),
        stdout: `MS-MedicalProfessionals k6 load result\n${JSON.stringify(summary, null, 2)}\n`,
    };
}
