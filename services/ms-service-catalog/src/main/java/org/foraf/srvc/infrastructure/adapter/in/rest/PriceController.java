package org.foraf.srvc.infrastructure.adapter.in.rest;

import jakarta.validation.Valid;
import org.foraf.srvc.domain.port.in.ChangePriceCommand;
import org.foraf.srvc.domain.port.in.PriceUseCase;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The single standard price of every service. Role access (ADMIN and RECEPTIONIST) is set in {@code SecurityConfig}. */
@RestController
@RequestMapping("/api/v1/catalog/price")
public class PriceController {

    private final PriceUseCase prices;

    public PriceController(PriceUseCase prices) {
        this.prices = prices;
    }

    @GetMapping
    public PriceResponse get() {
        return PriceResponse.from(prices.current());
    }

    @PutMapping
    public PriceResponse change(@Valid @RequestBody ChangePriceRequest request, Authentication authentication) {
        return PriceResponse.from(prices.change(new ChangePriceCommand(request.price(),
                CallerContext.actor(authentication))));
    }
}
