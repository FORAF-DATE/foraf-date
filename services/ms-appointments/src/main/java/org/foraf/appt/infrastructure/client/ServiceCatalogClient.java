package org.foraf.appt.infrastructure.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.ServiceCatalog;
import org.foraf.appt.application.port.Specialist;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class ServiceCatalogClient implements ServiceCatalog {

    private final RestClient client;

    public ServiceCatalogClient(@Value("${appt.catalog.base-url}") String baseUrl,
                                @Value("${appt.catalog.secret}") String secret) {
        this.client = PlatformClient.create(baseUrl, secret);
    }

    @Override
    @Retry(name = "serviceCatalog")
    @CircuitBreaker(name = "serviceCatalog")
    public List<Specialist> specialistsFor(UUID serviceId) {
        try {
            return client.get().uri("/internal/v1/services/{id}/specialists", serviceId).retrieve()
                    .body(new ParameterizedTypeReference<List<Specialist>>() {
                    });
        } catch (HttpClientErrorException.NotFound missing) {
            throw new NotFoundException("The service does not exist");
        }
    }

    /** Read internally, as the public catalog hides a deactivated service. */
    @Override
    @Retry(name = "serviceCatalog")
    @CircuitBreaker(name = "serviceCatalog")
    public String serviceName(UUID serviceId) {
        return client.get().uri("/internal/v1/services/{id}", serviceId).retrieve().body(NamedService.class).name();
    }

    @Override
    @Retry(name = "serviceCatalog")
    @CircuitBreaker(name = "serviceCatalog")
    public BigDecimal standardPrice() {
        return client.get().uri("/internal/v1/price").retrieve().body(Price.class).amount();
    }

    record Price(BigDecimal amount) {
    }

    record NamedService(String name) {
    }
}
