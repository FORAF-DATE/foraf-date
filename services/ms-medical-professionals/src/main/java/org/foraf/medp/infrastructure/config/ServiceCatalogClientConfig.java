package org.foraf.medp.infrastructure.config;

import java.net.http.HttpClient;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** The HTTP client and virtual-thread executor used to call MS-ServiceCatalog. */
@Configuration
public class ServiceCatalogClientConfig {

    @Bean
    RestClient serviceCatalogRestClient(ServiceCatalogProperties properties) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build());
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(requestFactory).build();
    }

    /** Each call runs on its own virtual thread, so waiting for the network never ties up a platform thread. */
    @Bean(destroyMethod = "close")
    ExecutorService serviceCatalogExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
