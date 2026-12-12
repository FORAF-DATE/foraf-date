package org.foraf.srvc.application.command;

import org.foraf.srvc.domain.model.PriceChangedEvent;
import org.foraf.srvc.domain.model.StandardPrice;
import org.foraf.srvc.domain.port.in.ChangePriceCommand;
import org.foraf.srvc.domain.port.in.PriceUseCase;
import org.foraf.srvc.domain.port.out.StandardPriceRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Reads and changes the standard price. A change and its history entry are written in one transaction; the
 * caches that hold prices are evicted after commit by {@link ServiceChangeDispatcher}.
 */
@Service
public class PriceHandler implements PriceUseCase {

    private final StandardPriceRepository prices;
    private final ApplicationEventPublisher events;

    public PriceHandler(StandardPriceRepository prices, ApplicationEventPublisher events) {
        this.prices = prices;
        this.events = events;
    }

    @Override
    @Transactional(readOnly = true)
    public StandardPrice current() {
        return prices.current();
    }

    @Override
    @Transactional
    public StandardPrice change(ChangePriceCommand command) {
        StandardPrice next = new StandardPrice(command.price(), command.actor(), Instant.now());
        StandardPrice current = prices.current();
        if (current.amount().compareTo(next.amount()) == 0) {
            return current;
        }
        prices.replace(next);
        events.publishEvent(new PriceChangedEvent(next));
        return next;
    }
}
