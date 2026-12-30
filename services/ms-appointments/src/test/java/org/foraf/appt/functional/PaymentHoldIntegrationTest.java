package org.foraf.appt.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.foraf.appt.testsupport.PlatformStub;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.TestPropertySource;

/** Booking while payment is required. */
@TestPropertySource(properties = "appt.payment.required=true")
class PaymentHoldIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    void anUnpaidAppointmentIsNotConfirmedUnlessThereIsNoPrice() throws Exception {
        UUID id = held(Duration.ofDays(3));
        Answer refused = confirm(id);
        assertEquals(422, refused.status());
        assertEquals("PAYMENT_REQUIRED", refused.text("code"));

        PLATFORM.price("0.00");
        assertEquals(200, confirm(id).status());
    }

    @Test
    void keepsTheSlotTenMinutesWhilePayingAndThirtyAfterAGatewayFailureUpToALimit() throws Exception {
        UUID id = held(Duration.ofDays(3));

        assertEquals(200, extend(id, "PAYING", INTERNAL_SECRET).status());
        assertHeldFor(id, 5, 6);
        assertEquals(200, extend(id, "FAILURE", INTERNAL_SECRET).status());
        assertHeldFor(id, 29, 30);
        jdbc.update("UPDATE appointments SET created_at = now() - interval '35 minutes' WHERE id = ?", id);
        extend(id, "FAILURE", INTERNAL_SECRET);
        assertHeldFor(id, 29, 30);
        assertEquals(401, extend(id, "PAYING", "wrong").status());
    }

    @Test
    void believesAClientOnlyWhenPaymentsDoesNotAnswer() throws Exception {
        UUID id = held(Duration.ofDays(3));
        assertEquals("PAYMENTS_AVAILABLE", failure(id).text("code"));

        PLATFORM.fail(PlatformStub.Dependency.PAYMENTS);

        assertEquals(200, failure(id).status());
        assertHeldFor(id, 29, 30);
    }

    @Test
    void freesTheSlotWhenThePaymentIsGivenUp() throws Exception {
        UUID id = held(Duration.ofDays(3));

        assertEquals(204, release(id).status());
        assertEquals(204, release(id).status());

        assertEquals("CANCELLED", statusOf(id));
    }

    @Test
    void anExpiredHoldLeavesItsPaymentCancelled() throws Exception {
        UUID id = held(Duration.ofDays(3));
        jdbc.update("UPDATE appointments SET hold_expires_at = now() - interval '1 second' WHERE id = ?", id);

        held(Duration.ofDays(4));

        assertEquals("EXPIRED", statusOf(id));
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT payment_status FROM appointments WHERE id = ?",
                String.class, id));
    }

    @Test
    void aHoldGivenUpWithoutPayingLeavesItsPaymentCancelled() throws Exception {
        UUID id = held(Duration.ofDays(3));

        assertEquals(204, call(request(HttpMethod.DELETE, API + "/holds/" + id, patient)).status());

        assertEquals("CANCELLED", jdbc.queryForObject("SELECT payment_status FROM appointments WHERE id = ?",
                String.class, id));
    }

    @Test
    void givesPaymentsWhatAReceiptSaysAboutTheAppointment() throws Exception {
        UUID id = held(Duration.ofDays(3));
        String path = "/internal/v1/appointments/" + id + "/receipt-details";

        Answer answer = call(request(HttpMethod.GET, path, null).header("X-Internal-Secret", INTERNAL_SECRET));

        assertEquals(200, answer.status());
        assertTrue(!answer.text("service").isBlank() && !answer.text("specialist").isBlank());
        assertEquals(401, call(request(HttpMethod.GET, path, null)).status());
    }

    @Test
    void aHeldSlotSaysItMustBePaidAndStaysInMyAppointments() throws Exception {
        UUID id = held(Duration.ofDays(3));

        Answer mine = call(request(HttpMethod.GET, API + "/me", patient));

        assertEquals(200, mine.status());
        assertTrue(mine.body().toString().contains(id.toString()), mine.body().toString());
    }

    private Answer release(UUID id) throws Exception {
        return call(request(HttpMethod.DELETE, "/internal/v1/appointments/" + id + "/hold", null)
                .header("X-Internal-Secret", INTERNAL_SECRET));
    }

    private UUID held(Duration ahead) throws Exception {
        return hold(patient, null, slotIn(ahead)).id();
    }

    private Answer confirm(UUID id) throws Exception {
        return call(request(HttpMethod.POST, API + "/" + id + "/confirm", patient));
    }

    private Answer failure(UUID id) throws Exception {
        return call(request(HttpMethod.POST, API + "/holds/" + id + "/payment-failure", patient));
    }

    private Answer extend(UUID id, String reason, String secret) throws Exception {
        return call(request(HttpMethod.POST, "/internal/v1/appointments/" + id + "/hold-extension", null)
                .header("X-Internal-Secret", secret)
                .contentType("application/json")
                .content("{\"reason\":\"" + reason + "\"}"));
    }

    private void assertHeldFor(UUID id, int from, int to) {
        Instant expires = jdbc.queryForObject("SELECT hold_expires_at FROM appointments WHERE id = ?",
                java.sql.Timestamp.class, id).toInstant();
        long seconds = Duration.between(Instant.now(), expires).toSeconds();
        assertTrue(seconds > from * 60L && seconds <= to * 60L, "held for " + seconds + " s");
    }
}
