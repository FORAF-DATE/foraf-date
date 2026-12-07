package org.forafdate.mspatients.repository;

import java.util.Optional;
import org.forafdate.mspatients.model.WelcomeEventAttempt;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WelcomeEventOutbox {

    private final JdbcClient jdbc;

    public WelcomeEventOutbox(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<WelcomeEventAttempt> claim() {
        return jdbc.sql("""
                UPDATE outbox
                SET attempt_count = attempt_count + 1,
                    next_attempt_at = statement_timestamp() + interval '1 minute'
                WHERE event_id = (
                    SELECT event_id FROM outbox
                    WHERE status = 'PENDING' AND next_attempt_at <= statement_timestamp()
                    ORDER BY next_attempt_at, created_at, event_id
                    LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                RETURNING event_id, attempt_count,
                    jsonb_build_object('eventId', event_id, 'name', payload->>'fullName',
                                       'contactEmail', payload->>'contactEmail')::text AS body
                """)
                .query(WelcomeEventAttempt.class)
                .optional();
    }

    public void acknowledge(WelcomeEventAttempt attempt) {
        jdbc.sql("""
                UPDATE outbox
                SET status = 'ACKNOWLEDGED',
                    acknowledged_at = statement_timestamp(),
                    next_attempt_at = NULL
                WHERE event_id = :eventId AND status = 'PENDING' AND attempt_count = :attemptCount
                """)
                .param("eventId", attempt.eventId())
                .param("attemptCount", attempt.attemptCount())
                .update();
    }

    public void retry(WelcomeEventAttempt attempt, long delaySeconds) {
        jdbc.sql("""
                UPDATE outbox
                SET next_attempt_at = statement_timestamp() + :delaySeconds * interval '1 second'
                WHERE event_id = :eventId AND status = 'PENDING' AND attempt_count = :attemptCount
                """)
                .param("delaySeconds", delaySeconds)
                .param("eventId", attempt.eventId())
                .param("attemptCount", attempt.attemptCount())
                .update();
    }
}
