package org.foraf.medp.infrastructure.config;

import io.grpc.ChannelCredentials;
import io.grpc.Grpc;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.TlsChannelCredentials;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/** The HTTP client, gRPC channel, and virtual-thread executor used to call MS-ServiceCatalog. */
@Configuration
public class ServiceCatalogClientConfig {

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

    /** Each call runs on its own virtual thread, so waiting for the network never ties up a platform thread. */
    @Bean(destroyMethod = "close")
    ExecutorService serviceCatalogExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
