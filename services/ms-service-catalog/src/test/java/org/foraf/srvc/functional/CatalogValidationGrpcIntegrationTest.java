package org.foraf.srvc.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.CatalogValidationServiceGrpc;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ListSpecialtiesRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ListSpecialtiesResponse;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.RejectionReason;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ServiceSummary;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.SpecialtyServicesRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.SpecialtyServicesResponse;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.StandardPriceRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ValidationRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ValidationResponse;
import org.foraf.srvc.testsupport.AuthStub;
import org.foraf.srvc.testsupport.MedpStub;
import org.foraf.srvc.testsupport.TestJwtKeys;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Calls the catalog's real gRPC server with a real client; MS-Medical-Professionals is the local stub. */
class CatalogValidationGrpcIntegrationTest extends AbstractApiIntegrationTest {

    private static ManagedChannel channel;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @BeforeAll
    static void connect() {
        channel = ManagedChannelBuilder.forAddress("localhost", GRPC_PORT).usePlaintext().build();
    }

    @AfterAll
    static void disconnect() throws InterruptedException {
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }

    private CatalogValidationServiceGrpc.CatalogValidationServiceBlockingStub stub(String token) {
        CatalogValidationServiceGrpc.CatalogValidationServiceBlockingStub stub =
                CatalogValidationServiceGrpc.newBlockingStub(channel).withDeadlineAfter(30, TimeUnit.SECONDS);
        if (token != null) {
            Metadata headers = new Metadata();
            headers.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer " + token);
            stub = stub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
        }
        return stub;
    }

    private ValidationResponse validate(String token, Object serviceId, Object specialistId) {
        return stub(token).validateServiceAndSpecialist(ValidationRequest.newBuilder()
                .setServiceId(serviceId.toString()).setSpecialistId(specialistId.toString()).build());
    }

    private Status.Code failureOf(String token, Object serviceId, Object specialistId) {
        return assertThrows(StatusRuntimeException.class, () -> validate(token, serviceId, specialistId)).getStatus()
                .getCode();
    }

    // --- standard price

    @Test
    void anySignedInUserReadsTheStandardPriceInCents() {
        var price = stub(TestJwtKeys.token("PATIENT")).getStandardPrice(StandardPriceRequest.getDefaultInstance());

        assertEquals(standardPrice().movePointRight(2).longValueExact(), price.getAmountCents());
        assertEquals("USD", price.getCurrency());
        assertEquals(Status.Code.UNAUTHENTICATED, assertThrows(StatusRuntimeException.class,
                () -> stub(null).getStandardPrice(StandardPriceRequest.getDefaultInstance())).getStatus().getCode());
    }

    // --- authentication and roles

    @Test
    void aCallWithoutAValidTokenIsUnauthenticated() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);

        assertEquals(Status.Code.UNAUTHENTICATED, failureOf(null, serviceId, specialist.id()));
        assertEquals(Status.Code.UNAUTHENTICATED, failureOf("not-a-jwt", serviceId, specialist.id()));
        assertEquals(Status.Code.UNAUTHENTICATED,
                failureOf(TestJwtKeys.expiredToken("ADMINISTRATOR"), serviceId, specialist.id()));
        assertEquals(Status.Code.UNAUTHENTICATED,
                failureOf(TestJwtKeys.tokenSignedWithAnotherKey("ADMINISTRATOR"), serviceId, specialist.id()));
        assertTrue(MEDP.requests().isEmpty());
    }

    @Test
    void aSessionSignedOutOfMsAuthIsUnauthenticated() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);
        String signedOut = TestJwtKeys.token("ADMINISTRATOR");
        assertTrue(validate(signedOut, serviceId, specialist.id()).getValid());

        AuthStub.INSTANCE.revoke(signedOut);

        assertEquals(Status.Code.UNAUTHENTICATED, failureOf(signedOut, serviceId, specialist.id()));
        assertTrue(validate(adminToken, serviceId, specialist.id()).getValid());
    }

    @Test
    void administratorsReceptionistsAndServicesMayCallAndOphthalmologistsAndPatientsMayNot() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);

        for (String token : new String[] {adminToken, receptionistToken, internalToken}) {
            assertTrue(validate(token, serviceId, specialist.id()).getValid());
        }
        for (String token : new String[] {ophthalmologistToken, patientToken}) {
            assertEquals(Status.Code.PERMISSION_DENIED, failureOf(token, serviceId, specialist.id()));
        }
    }

    @Test
    void malformedIdsAreInvalidArguments() {
        assertEquals(Status.Code.INVALID_ARGUMENT, failureOf(adminToken, "not-a-uuid", UUID.randomUUID()));
        assertEquals(Status.Code.INVALID_ARGUMENT, failureOf(adminToken, UUID.randomUUID(), "123"));
        assertEquals(Status.Code.INVALID_ARGUMENT, failureOf(adminToken, "", ""));
    }

    // --- services by specialty

    private SpecialtyServicesResponse servicesOf(String token, Object... specialtyIds) {
        Metadata headers = new Metadata();
        headers.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer " + token);
        SpecialtyServicesRequest.Builder request = SpecialtyServicesRequest.newBuilder();
        for (Object specialtyId : specialtyIds) {
            request.addSpecialtyIds(specialtyId.toString());
        }
        return CatalogValidationServiceGrpc.newBlockingStub(channel).withDeadlineAfter(30, TimeUnit.SECONDS)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                .listServicesBySpecialties(request.build());
    }

    // --- specialties

    private ListSpecialtiesResponse specialtiesOf(String token, Object... specialtyIds) {
        Metadata headers = new Metadata();
        headers.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer " + token);
        ListSpecialtiesRequest.Builder request = ListSpecialtiesRequest.newBuilder();
        for (Object specialtyId : specialtyIds) {
            request.addSpecialtyIds(specialtyId.toString());
        }
        return CatalogValidationServiceGrpc.newBlockingStub(channel).withDeadlineAfter(30, TimeUnit.SECONDS)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                .listSpecialties(request.build());
    }

    @Test
    void staffAndServicesListTheSpecialtiesAndEveryoneElseIsDenied() {
        for (String token : new String[] {adminToken, ophthalmologistToken, receptionistToken, internalToken}) {
            assertTrue(specialtiesOf(token).getSpecialtiesCount() >= 5);
        }
        ListSpecialtiesResponse retina = specialtiesOf(adminToken, RETINA);
        assertEquals(1, retina.getSpecialtiesCount());
        assertEquals(RETINA.toString(), retina.getSpecialties(0).getId());
        assertTrue(retina.getSpecialties(0).getActive());
        assertFalse(retina.getSpecialties(0).getName().isEmpty());
        assertEquals(Status.Code.PERMISSION_DENIED,
                assertThrows(StatusRuntimeException.class, () -> specialtiesOf(patientToken)).getStatus().getCode());
        assertEquals(Status.Code.INVALID_ARGUMENT,
                assertThrows(StatusRuntimeException.class, () -> specialtiesOf(adminToken, "retina")).getStatus().getCode());
    }

    @Test
    void listsTheActiveServicesWhosePrimaryOrCompatibleSpecialtyIsRequested() throws Exception {
        String primary = createService(RETINA, null).get("id").asText();
        String compatible = createService(CORNEA, Set.of(RETINA)).get("id").asText();
        String other = createService(GLAUCOMA, null).get("id").asText();
        String inactive = createService(RETINA, null).get("id").asText();
        setServiceActive(inactive, false);

        List<String> ids = servicesOf(ophthalmologistToken, RETINA).getServicesList().stream()
                .map(ServiceSummary::getId).toList();

        assertTrue(ids.containsAll(List.of(primary, compatible)));
        assertFalse(ids.contains(other));
        assertFalse(ids.contains(inactive));
        assertEquals(0, servicesOf(adminToken).getServicesCount());
    }

    @Test
    void everyKnownRoleMayListServicesBySpecialtyButTheIdsMustBeValid() {
        for (String token : new String[] {receptionistToken, internalToken}) {
            servicesOf(token, RETINA);
        }
        assertEquals(Status.Code.PERMISSION_DENIED,
                assertThrows(StatusRuntimeException.class, () -> servicesOf(patientToken, RETINA)).getStatus().getCode());
        assertEquals(Status.Code.INVALID_ARGUMENT,
                assertThrows(StatusRuntimeException.class, () -> servicesOf(adminToken, "retina")).getStatus().getCode());
    }

    // --- validation results

    @Test
    void aCompatibleSpecialistIsValidAndTheResponseCarriesTheServiceData() throws Exception {
        JsonNode service = createService(RETINA, Set.of(GLAUCOMA));
        MedpStub.Specialist primary = MEDP.register("Ana", true, RETINA);
        MedpStub.Specialist compatible = MEDP.register("Beto", true, GLAUCOMA);

        for (MedpStub.Specialist specialist : new MedpStub.Specialist[] {primary, compatible}) {
            ValidationResponse response = validate(adminToken, service.get("id").asText(), specialist.id());

            assertTrue(response.getValid());
            assertEquals(RejectionReason.REJECTION_REASON_UNSPECIFIED, response.getRejectionReason());
            assertEquals(30, response.getDurationMinutes());
            assertEquals(standardPrice().toPlainString(), response.getPrice());
            assertEquals(service.get("name").asText(), response.getServiceName());
        }
    }

    @Test
    void aSpecialistWhoSelectedServicesIsOnlyValidForThose() throws Exception {
        String selected = createService(RETINA, null).get("id").asText();
        String other = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Elena", true, RETINA);
        MEDP.select(specialist, UUID.fromString(selected));

        assertTrue(validate(adminToken, selected, specialist.id()).getValid());
        ValidationResponse rejected = validate(adminToken, other, specialist.id());
        assertFalse(rejected.getValid());
        assertEquals(RejectionReason.SERVICE_NOT_SELECTED, rejected.getRejectionReason());
    }

    @Test
    void everyRejectionReasonIsReportedWithTheServiceDataWhenTheServiceExists() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist mismatch = MEDP.register("Carla", true, CORNEA);
        MedpStub.Specialist inactive = MEDP.register("Dario", false, RETINA);

        ValidationResponse mismatched = validate(adminToken, serviceId, mismatch.id());
        assertFalse(mismatched.getValid());
        assertEquals(RejectionReason.SPECIALTY_MISMATCH, mismatched.getRejectionReason());
        assertEquals(30, mismatched.getDurationMinutes());
        assertEquals(RejectionReason.SPECIALIST_INACTIVE, validate(adminToken, serviceId, inactive.id()).getRejectionReason());
        assertEquals(RejectionReason.SPECIALIST_NOT_FOUND, validate(adminToken, serviceId, UUID.randomUUID()).getRejectionReason());
    }

    @Test
    void aMissingOrInactiveServiceIsRejectedWithoutAskingTheSpecialistDirectory() throws Exception {
        String inactiveId = createService(RETINA, null).get("id").asText();
        setServiceActive(inactiveId, false);
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);

        ValidationResponse inactive = validate(adminToken, inactiveId, specialist.id());
        ValidationResponse missing = validate(adminToken, UUID.randomUUID(), specialist.id());

        assertEquals(RejectionReason.SERVICE_INACTIVE, inactive.getRejectionReason());
        assertFalse(inactive.getServiceName().isEmpty());
        assertEquals(RejectionReason.SERVICE_NOT_FOUND, missing.getRejectionReason());
        assertTrue(missing.getServiceName().isEmpty());
        assertTrue(MEDP.requests().isEmpty());
    }

    @Test
    void theCallersTokenIsRelayedToTheSpecialistDirectory() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);

        validate(adminToken, serviceId, specialist.id());

        assertEquals("Bearer " + adminToken, MEDP.requests().get(0).authorization());
        assertTrue(MEDP.requests().get(0).path().endsWith(specialist.id().toString()));
    }

    // --- directory failures

    @Test
    void anUnavailableSpecialistDirectoryIsUnavailable() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MEDP.failWith(500);

        assertEquals(Status.Code.UNAVAILABLE, failureOf(adminToken, serviceId, UUID.randomUUID()));
        assertTrue(MEDP.requests().size() > 1, "failed lookups are retried");
    }

    @Test
    void aSlowSpecialistDirectoryIsCutOffAndReportedAsUnavailable() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);
        MEDP.answerAfter(4000);

        long started = System.currentTimeMillis();
        assertEquals(Status.Code.UNAVAILABLE, failureOf(adminToken, serviceId, specialist.id()));

        assertTrue(System.currentTimeMillis() - started < 12000);
    }

    @Test
    void aTokenRejectedByTheSpecialistDirectoryIsPermissionDenied() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MEDP.failWith(403);

        assertEquals(Status.Code.PERMISSION_DENIED, failureOf(adminToken, serviceId, UUID.randomUUID()));
        assertEquals(1, MEDP.requests().size());
        assertEquals(CircuitBreaker.State.CLOSED, breakers.circuitBreaker("specialistClient").getState());
    }

    @Test
    void repeatedFailuresOpenTheCircuitSoLaterCallsFailFastWithoutReachingTheDirectory() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MEDP.failWith(500);
        CircuitBreaker breaker = breakers.circuitBreaker("specialistClient");

        for (int i = 0; i < 6 && breaker.getState() != CircuitBreaker.State.OPEN; i++) {
            assertEquals(Status.Code.UNAVAILABLE, failureOf(adminToken, serviceId, UUID.randomUUID()));
        }
        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
        int callsWhenOpen = MEDP.requests().size();

        assertEquals(Status.Code.UNAVAILABLE, failureOf(adminToken, serviceId, UUID.randomUUID()));
        assertEquals(callsWhenOpen, MEDP.requests().size());

        String inactive = createService(RETINA, null).get("id").asText();
        setServiceActive(inactive, false);
        assertEquals(RejectionReason.SERVICE_INACTIVE, validate(adminToken, inactive, UUID.randomUUID()).getRejectionReason());
    }
}
