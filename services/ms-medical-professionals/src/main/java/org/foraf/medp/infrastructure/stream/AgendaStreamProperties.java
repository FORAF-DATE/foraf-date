package org.foraf.medp.infrastructure.stream;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Lifecycle of the agenda stream: how long a connection stays open before the client must reconnect, and how often
 * an idle connection receives a heartbeat so proxies keep it open and dead clients are detected.
 */
@ConfigurationProperties(prefix = "medp.stream")
public record AgendaStreamProperties(
        @DefaultValue("30m") Duration timeout,
        @DefaultValue("25s") Duration heartbeatInterval) {
}
