package org.foraf.medp.unit.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.grpc.ConnectivityState;
import io.grpc.ManagedChannel;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import org.foraf.medp.infrastructure.config.ServiceCatalogClientConfig;
import org.foraf.medp.infrastructure.config.ServiceCatalogProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ServiceCatalogClientConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ServiceCatalogClientConfig.class);

    @Test
    void connectsToTheCatalogAtStartupWithoutAnyCall() throws IOException {
        try (ServerSocket catalog = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            catalog.setSoTimeout(5_000);

            startedWith(catalog.getLocalPort()).run(context -> {
                try (Socket connection = catalog.accept()) {
                    assertThat(connection.isConnected()).isTrue();
                }
            });
        }
    }

    @Test
    void startsWhenTheCatalogIsUnavailable() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }

        assertThatCode(() -> startedWith(closedPort).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ManagedChannel.class).getState(false)).isNotEqualTo(ConnectivityState.IDLE);
        })).doesNotThrowAnyException();
    }

    private ApplicationContextRunner startedWith(int port) {
        ServiceCatalogProperties properties = new ServiceCatalogProperties("http://localhost:" + port,
                "127.0.0.1:" + port, "", "", Duration.ofSeconds(1), Duration.ofMillis(1500), Duration.ofMinutes(10));
        return runner.withBean(ServiceCatalogProperties.class, () -> properties);
    }
}
