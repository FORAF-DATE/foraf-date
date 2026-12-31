package org.foraf.pay.adapter.out.grpc;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.grpc.ChannelCredentials;
import io.grpc.Grpc;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.TlsChannelCredentials;
import io.grpc.stub.MetadataUtils;
import jakarta.annotation.PreDestroy;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import org.foraf.pay.adapter.out.grpc.proto.CatalogValidationServiceGrpc;
import org.foraf.pay.adapter.out.grpc.proto.StandardPriceRequest;
import org.foraf.pay.adapter.out.grpc.proto.StandardPriceResponse;
import org.foraf.pay.application.port.DependencyUnavailableException;
import org.foraf.pay.application.port.StandardPrice;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class CatalogPriceClient implements StandardPrice {

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);

    private final ManagedChannel channel;

    CatalogPriceClient(@Value("${pay.catalog.grpc-address}") String address,
                       @Value("${pay.catalog.grpc-ca-certificate-b64:}") String caCertificateB64,
                       @Value("${pay.catalog.grpc-authority:}") String authority) {
        this.channel = channel(address, caCertificateB64, authority);
    }

    /**
     * In AWS the calls go through an Application Load Balancer that only accepts HTTPS: the channel trusts the
     * certificate given in the configuration and checks its name. Without one (local, tests) it is plain text.
     */
    private static ManagedChannel channel(String address, String caCertificateB64, String authority) {
        if (!StringUtils.hasText(caCertificateB64)) {
            return ManagedChannelBuilder.forTarget(address).usePlaintext().build();
        }
        ChannelCredentials credentials;
        try {
            credentials = TlsChannelCredentials.newBuilder()
                    .trustManager(new ByteArrayInputStream(Base64.getDecoder().decode(caCertificateB64)))
                    .build();
        } catch (IOException exception) {
            throw new UncheckedIOException("The gRPC certificate of MS-ServiceCatalog cannot be read", exception);
        }
        ManagedChannelBuilder<?> builder = Grpc.newChannelBuilder(address, credentials)
                // The load balancer name resolves to one address per zone: use all of them.
                .defaultLoadBalancingPolicy("round_robin");
        if (StringUtils.hasText(authority)) {
            builder.overrideAuthority(authority);
        }
        return builder.build();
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
