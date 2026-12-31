package org.foraf.medp.infrastructure.config;

import io.grpc.ChannelCredentials;
import io.grpc.Grpc;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;
import io.grpc.TlsChannelCredentials;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.foraf.medp.infrastructure.client.proto.CatalogValidationServiceGrpc;
import org.foraf.medp.infrastructure.client.proto.ListSpecialtiesRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/** The HTTP client, gRPC channel, and virtual-thread executor used to call MS-ServiceCatalog. */
@Configuration
public class ServiceCatalogClientConfig {

    private static final Logger log = LoggerFactory.getLogger(ServiceCatalogClientConfig.class);

    @Bean
    RestClient serviceCatalogRestClient(ServiceCatalogProperties properties) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build());
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(requestFactory).build();
    }

    /**
     * In AWS the calls go through an Application Load Balancer, which balances each gRPC call between the catalog
     * tasks and only accepts HTTPS: the channel trusts the certificate given in the configuration and checks its
     * name. Without a certificate (local Docker Compose, tests) the channel is plain text.
     */
    @Bean(destroyMethod = "shutdown")
    ManagedChannel serviceCatalogChannel(ServiceCatalogProperties properties) {
        if (!StringUtils.hasText(properties.grpcCaCertificateB64())) {
            return connecting(ManagedChannelBuilder.forTarget(properties.grpcAddress()).usePlaintext().build());
        }
        ChannelCredentials credentials;
        try {
            credentials = TlsChannelCredentials.newBuilder()
                    .trustManager(new ByteArrayInputStream(Base64.getDecoder().decode(properties.grpcCaCertificateB64())))
                    .build();
        } catch (IOException exception) {
            throw new UncheckedIOException("The gRPC certificate of MS-ServiceCatalog cannot be read", exception);
        }
        ManagedChannelBuilder<?> builder = Grpc.newChannelBuilder(properties.grpcAddress(), credentials)
                // The load balancer name resolves to one address per zone: use all of them.
                .defaultLoadBalancingPolicy("round_robin");
        if (StringUtils.hasText(properties.grpcAuthority())) {
            builder.overrideAuthority(properties.grpcAuthority());
        }
        return connecting(builder.build());
    }

    /**
     * A gRPC channel connects on its first call, which would spend its deadline doing so. This starts connecting
     * in the background: the service starts whether or not the catalog answers.
     */
    private static ManagedChannel connecting(ManagedChannel channel) {
        channel.getState(true);
        return channel;
    }

    /**
     * The first gRPC call of a new process is several times slower than the next ones and can miss its deadline.
     * One call is made at startup, in the background, so that no user pays for it. It carries no token: the catalog
     * rejects it, and that answer is all it needs.
     */
    @Bean
    ApplicationRunner serviceCatalogWarmUp(ManagedChannel serviceCatalogChannel,
                                           ExecutorService serviceCatalogExecutor) {
        return arguments -> serviceCatalogExecutor.execute(() -> {
            try {
                CatalogValidationServiceGrpc.newBlockingStub(serviceCatalogChannel)
                        .withDeadlineAfter(10, TimeUnit.SECONDS)
                        .listSpecialties(ListSpecialtiesRequest.getDefaultInstance());
            } catch (StatusRuntimeException answer) {
                log.debug("Warm-up call to MS-ServiceCatalog ended with {}", answer.getStatus().getCode());
            }
        });
    }

    /** Each call runs on its own virtual thread, so waiting for the network never ties up a platform thread. */
    @Bean(destroyMethod = "close")
    ExecutorService serviceCatalogExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
