package org.foraf.pay.adapter.out.grpc;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.stub.MetadataUtils;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.TimeUnit;
import org.foraf.pay.adapter.out.grpc.proto.CatalogValidationServiceGrpc;
import org.foraf.pay.adapter.out.grpc.proto.StandardPriceRequest;
import org.foraf.pay.adapter.out.grpc.proto.StandardPriceResponse;
import org.foraf.pay.application.port.DependencyUnavailableException;
import org.foraf.pay.application.port.StandardPrice;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class CatalogPriceClient implements StandardPrice {

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);

    private final ManagedChannel channel;

    CatalogPriceClient(@Value("${pay.catalog.grpc-address}") String address) {
        this.channel = ManagedChannelBuilder.forTarget(address).usePlaintext().build();
    }

    @Override
    @Retry(name = "catalog", fallbackMethod = "unavailable")
    @CircuitBreaker(name = "catalog")
    public Price current(String userToken) {
        Metadata headers = new Metadata();
        headers.put(AUTHORIZATION, "Bearer " + userToken);
        StandardPriceResponse price = CatalogValidationServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                .withDeadlineAfter(2, TimeUnit.SECONDS)
                .getStandardPrice(StandardPriceRequest.getDefaultInstance());
        return new Price(price.getAmountCents(), price.getCurrency());
    }

    Price unavailable(String userToken, Throwable failure) {
        throw new DependencyUnavailableException("The price is not available");
    }

    @PreDestroy
    void close() {
        channel.shutdown();
    }
}
