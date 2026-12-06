package org.forafdate.mspatients.repository;

import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.forafdate.mspatients.model.WelcomeEventAttempt;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WelcomeEventOutbox {

    private final JdbcClient jdbc;
    private final boolean includeWhatsapp;

    public WelcomeEventOutbox(JdbcClient jdbc,
            @Value("${patients.webhook.whatsapp-enabled:false}") boolean includeWhatsapp) {
        this.jdbc = jdbc;
        this.includeWhatsapp = includeWhatsapp;
    }

    public Optional<WelcomeEventAttempt> claim(int maxAttempts) {
        return jdbc.sql("""
                UPDATE outbox
                SET attempt_count = attempt_count + 1,
                    next_attempt_at = statement_timestamp() + interval '1 minute'
                WHERE event_id = (
                    SELECT event_id FROM outbox
                    WHERE status = 'PENDING' AND next_attempt_at <= statement_timestamp()
                        AND attempt_count < :maxAttempts
                    ORDER BY next_attempt_at, created_at, event_id
                    LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                RETURNING event_id, attempt_count,
                    (jsonb_build_object('eventId', event_id, 'name', payload->>'fullName',
                                        'contactEmail', payload->>'contactEmail')
                     || CASE WHEN :includeWhatsapp THEN jsonb_build_object('whatsappNumber', (
                            SELECT whatsapp_number FROM patient_profiles WHERE id = outbox.patient_profile_id
                        )) ELSE '{}'::jsonb END)::text AS body
                """)
                .param("maxAttempts", maxAttempts)
                .param("includeWhatsapp", includeWhatsapp)
                .query(WelcomeEventAttempt.class)
                .optional();
    }

    public void expireExhaustedClaims(int maxAttempts) {
        jdbc.sql("""
                UPDATE outbox SET status = 'FAILED', next_attempt_at = NULL
                WHERE status = 'PENDING' AND attempt_count >= :maxAttempts
                    AND next_attempt_at <= statement_timestamp()
                """)
                .param("maxAttempts", maxAttempts)
                .update();
    }

    public void finish(WelcomeEventAttempt attempt, boolean acknowledged, boolean retry) {
        jdbc.sql("""
                UPDATE outbox
                SET status = :status,
                    acknowledged_at = CASE WHEN :acknowledged THEN statement_timestamp() END,
                    next_attempt_at = CASE WHEN :retry
                        THEN statement_timestamp() + :delaySeconds * interval '1 second' END
                WHERE event_id = :eventId AND status = 'PENDING' AND attempt_count = :attemptCount
                """)
                .param("status", acknowledged ? "ACKNOWLEDGED" : retry ? "PENDING" : "FAILED")
                .param("acknowledged", acknowledged)
                .param("retry", retry)
                .param("delaySeconds", 5 * (1 << (attempt.attemptCount() - 1)))
                .param("eventId", attempt.eventId())
                .param("attemptCount", attempt.attemptCount())
                .update();
    }
}
