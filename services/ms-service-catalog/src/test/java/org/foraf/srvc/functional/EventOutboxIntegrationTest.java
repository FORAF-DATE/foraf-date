package org.foraf.srvc.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.foraf.srvc.infrastructure.adapter.out.messaging.EventOutbox;
import org.foraf.srvc.infrastructure.adapter.out.messaging.OutboxDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

class EventOutboxIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private EventOutbox outbox;
    @Autowired
    private JdbcClient client;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private TopicExchange catalogEventsExchange;

    @Test
    void keepsTheEventsWhileTheBrokerFailsAndSendsThemInOrderAfterwards() {
        String first = "test.outbox." + UUID.randomUUID();
        String second = first + ".next";
        RabbitOperations unavailable = mock(RabbitOperations.class);
        when(unavailable.invoke(any())).thenThrow(new AmqpException("broker unavailable"));

        transaction.executeWithoutResult(status -> {
            // Keeps the scheduled dispatcher away; the lock is reentrant for the dispatchers used here.
            client.sql("SELECT pg_advisory_xact_lock(hashtext('event_outbox'))").query().listOfRows();
            outbox.store(first, Map.of("value", 1));
            outbox.store(second, Map.of("value", 2));

            new OutboxDispatcher(client, unavailable, catalogEventsExchange).dispatch();
            assertEquals(List.of(first, second), pending(first));

            new OutboxDispatcher(client, rabbit, catalogEventsExchange).dispatch();
            assertEquals(List.of(), pending(first));
            status.setRollbackOnly();
        });
    }

    @Test
    void aRolledBackChangeStoresNoEvent() {
        String routingKey = "test.outbox." + UUID.randomUUID();

        transaction.executeWithoutResult(status -> {
            outbox.store(routingKey, Map.of("value", 1));
            status.setRollbackOnly();
        });

        assertEquals(0, client.sql("SELECT count(*) FROM event_outbox WHERE routing_key = :key")
                .param("key", routingKey).query(Long.class).single());
    }

    private List<String> pending(String prefix) {
        return client.sql("""
                        SELECT routing_key FROM event_outbox
                        WHERE published_at IS NULL AND routing_key LIKE :prefix ORDER BY id
                        """)
                .param("prefix", prefix + "%").query(String.class).list();
    }
}
