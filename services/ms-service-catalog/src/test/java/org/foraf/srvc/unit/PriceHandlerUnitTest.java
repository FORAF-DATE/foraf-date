package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.NOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import org.foraf.srvc.application.command.PriceHandler;
import org.foraf.srvc.domain.exception.InvalidServiceException;
import org.foraf.srvc.domain.model.PriceChangedEvent;
import org.foraf.srvc.domain.model.StandardPrice;
import org.foraf.srvc.domain.port.in.ChangePriceCommand;
import org.foraf.srvc.domain.port.out.StandardPriceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class PriceHandlerUnitTest {

    private StandardPriceRepository prices;
    private ApplicationEventPublisher events;
    private PriceHandler handler;
    private StandardPrice current;

    @BeforeEach
    void setUp() {
        prices = mock(StandardPriceRepository.class);
        events = mock(ApplicationEventPublisher.class);
        handler = new PriceHandler(prices, events);
        current = new StandardPrice(new BigDecimal("25.00"), "system", NOW);
        when(prices.current()).thenReturn(current);
    }

    @Test
    void readsTheCurrentPrice() {
        assertSame(current, handler.current());
    }

    @Test
    void aChangeIsStoredWithItsActorAndPublished() {
        StandardPrice changed = handler.change(new ChangePriceCommand(new BigDecimal("30"), "reception-1"));

        assertEquals(new BigDecimal("30.00"), changed.amount());
        assertEquals("reception-1", changed.updatedBy());
        verify(prices).replace(changed);
        ArgumentCaptor<PriceChangedEvent> event = ArgumentCaptor.forClass(PriceChangedEvent.class);
        verify(events).publishEvent(event.capture());
        assertSame(changed, event.getValue().price());
    }

    @Test
    void repeatingTheCurrentPriceWritesAndPublishesNothing() {
        StandardPrice result = handler.change(new ChangePriceCommand(new BigDecimal("25"), "reception-1"));

        assertSame(current, result);
        verify(prices, never()).replace(any());
        verifyNoInteractions(events);
    }

    @Test
    void anInvalidPriceChangesNothing() {
        assertThrows(InvalidServiceException.class,
                () -> handler.change(new ChangePriceCommand(new BigDecimal("-1"), "reception-1")));
        assertThrows(InvalidServiceException.class,
                () -> handler.change(new ChangePriceCommand(new BigDecimal("1.234"), "reception-1")));

        verify(prices, never()).replace(any());
        verifyNoInteractions(events);
    }
}
