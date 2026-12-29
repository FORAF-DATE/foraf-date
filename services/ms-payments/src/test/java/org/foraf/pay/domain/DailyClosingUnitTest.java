package org.foraf.pay.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DailyClosingUnitTest {

    @Test
    void cashIsTotalledApartFromOnline() {
        DailyClosing closing = DailyClosing.of(List.of(
                movement(Movement.Type.CHARGE, PaymentMethod.COUNTER, 1500),
                movement(Movement.Type.CHARGE, PaymentMethod.COUNTER, 1500),
                movement(Movement.Type.REFUND, PaymentMethod.COUNTER, 1500),
                movement(Movement.Type.CHARGE, PaymentMethod.ONLINE, 1500)));

        assertEquals(new DailyClosing.Totals(3000, 1500), closing.cash());
        assertEquals(new DailyClosing.Totals(1500, 0), closing.online());
        assertEquals(new DailyClosing.Totals(4500, 1500), closing.total());
        assertEquals(1500, closing.cash().balanceCents());
    }

    private static Movement movement(Movement.Type type, PaymentMethod method, long cents) {
        return new Movement(UUID.randomUUID().toString(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                type, method, cents, "USD", UUID.randomUUID(), Instant.now());
    }
}
