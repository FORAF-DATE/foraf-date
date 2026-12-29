package org.foraf.pay.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.EnumSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-28T15:00:00Z");
    private static final UUID USER = UUID.randomUUID();

    private static Payment online(long amount) {
        return Payment.online(UUID.randomUUID(), UUID.randomUUID(), amount, "USD", USER, NOW);
    }

    private static Payment counter() {
        return Payment.atCounter(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", USER, NOW);
    }

    @Test
    void anOnlinePaymentWaitsAndACounterPaymentIsPaid() {
        assertEquals(PaymentStatus.PROCESSING, online(1500).status());
        assertEquals(PaymentStatus.PAID, counter().status());
    }

    @Test
    void nothingIsChargedWithoutAPrice() {
        assertThrows(InvalidPaymentException.class, () -> online(0));
        assertThrows(InvalidPaymentException.class, () -> online(-1));
    }

    @Test
    void onlyTheExpectedStatusChangesAreAllowed() {
        for (PaymentStatus from : PaymentStatus.values()) {
            var allowed = EnumSet.noneOf(PaymentStatus.class);
            for (PaymentStatus to : PaymentStatus.values()) {
                if (from.canBecome(to)) {
                    allowed.add(to);
                }
            }
            assertEquals(switch (from) {
                case PENDING -> EnumSet.of(PaymentStatus.PROCESSING, PaymentStatus.PAID);
                case PROCESSING -> EnumSet.of(PaymentStatus.PAID, PaymentStatus.PENDING, PaymentStatus.CANCELLED);
                case PAID -> EnumSet.of(PaymentStatus.REFUND_PENDING, PaymentStatus.FORFEITED);
                case REFUND_PENDING -> EnumSet.of(PaymentStatus.REFUNDED);
                case REFUNDED, FORFEITED, CANCELLED -> EnumSet.noneOf(PaymentStatus.class);
            }, allowed, from.name());
        }
        assertThrows(InvalidPaymentException.class, () -> counter().to(PaymentStatus.PENDING, NOW));
    }

    @Test
    void aChangeReturnsTheNextVersion() {
        Payment paid = online(1500).to(PaymentStatus.PAID, NOW.plusSeconds(5));

        assertEquals(2, paid.version());
        assertEquals(NOW.plusSeconds(5), paid.updatedAt());
        assertEquals(NOW, paid.createdAt());
    }

    @Test
    void theGatewayReferenceBelongsToAnOnlinePaymentAndIsSetOnce() {
        Payment referenced = online(1500).withProviderPaymentId("pi_1", NOW);

        assertEquals("pi_1", referenced.providerPaymentId());
        assertThrows(InvalidPaymentException.class, () -> referenced.withProviderPaymentId("pi_2", NOW));
        assertThrows(InvalidPaymentException.class, () -> counter().withProviderPaymentId("pi_1", NOW));
    }

    @Test
    void movementsKeepTheAmountOfThePaymentAndNeedItsStatus() {
        Payment paid = counter();
        Movement charge = Movement.charge(paid, USER, NOW);

        assertEquals(paid.id() + "#CHARGE", charge.id());
        assertEquals(1500, charge.amountCents());
        assertThrows(InvalidPaymentException.class, () -> Movement.refund(paid, USER, NOW));
        assertThrows(InvalidPaymentException.class, () -> Movement.charge(online(1500), USER, NOW));
    }
}
