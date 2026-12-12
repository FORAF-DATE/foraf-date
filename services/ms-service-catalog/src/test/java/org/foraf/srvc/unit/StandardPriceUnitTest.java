package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.NOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.foraf.srvc.domain.exception.InvalidServiceException;
import org.foraf.srvc.domain.model.StandardPrice;
import org.junit.jupiter.api.Test;

class StandardPriceUnitTest {

    private static StandardPrice price(BigDecimal amount) {
        return new StandardPrice(amount, "admin-1", NOW);
    }

    @Test
    void keepsTwoDecimalsAndAcceptsTheBounds() {
        assertEquals(new BigDecimal("25.00"), price(new BigDecimal("25")).amount());
        assertEquals(new BigDecimal("25.50"), price(new BigDecimal("25.5")).amount());
        assertEquals(new BigDecimal("25.50"), price(new BigDecimal("25.500")).amount());
        assertEquals(new BigDecimal("0.00"), price(BigDecimal.ZERO).amount());
        assertEquals(StandardPrice.MAX, price(StandardPrice.MAX).amount());
    }

    @Test
    void rejectsMoreThanTwoDecimals() {
        assertThrows(InvalidServiceException.class, () -> price(new BigDecimal("10.005")));
    }

    @Test
    void rejectsANegativeMissingOrTooLargePrice() {
        assertThrows(InvalidServiceException.class, () -> price(new BigDecimal("-0.01")));
        assertThrows(InvalidServiceException.class, () -> price(null));
        assertThrows(InvalidServiceException.class, () -> price(StandardPrice.MAX.add(new BigDecimal("0.01"))));
    }

    @Test
    void requiresTheActor() {
        assertThrows(InvalidServiceException.class, () -> new StandardPrice(BigDecimal.ONE, " ", NOW));
        assertThrows(InvalidServiceException.class, () -> new StandardPrice(BigDecimal.ONE, null, NOW));
    }
}
