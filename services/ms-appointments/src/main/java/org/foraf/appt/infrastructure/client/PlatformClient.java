package org.foraf.appt.infrastructure.client;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** An HTTP client for another service of the platform, with its shared secret and a time limit per call. */
final class PlatformClient {

    private PlatformClient() {
    }

    static RestClient create(String baseUrl, String secret) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory)
                .defaultHeader("X-Internal-Secret", secret)
                .build();
    }
}
