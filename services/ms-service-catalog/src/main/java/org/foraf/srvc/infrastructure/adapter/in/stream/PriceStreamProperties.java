package org.foraf.srvc.infrastructure.adapter.in.stream;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Lifecycle of the price stream: how long a connection stays open before the client must reconnect, and how often
 * an idle connection receives a heartbeat so proxies keep it open and dead clients are detected.
 */
@ConfigurationProperties(prefix = "srvc.stream")
public record PriceStreamProperties(
        @DefaultValue("30m") Duration timeout,
        @DefaultValue("25s") Duration heartbeatInterval) {
}
