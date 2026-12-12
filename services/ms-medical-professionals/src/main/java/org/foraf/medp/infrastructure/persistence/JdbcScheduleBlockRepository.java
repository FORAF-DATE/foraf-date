package org.foraf.medp.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.domain.BlockStatus;
import org.foraf.medp.domain.BlockType;
import org.foraf.medp.domain.OverlappingBlockException;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.ScheduleBlockNotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
public class JdbcScheduleBlockRepository implements ScheduleBlockRepository {

    private static final String OVERLAP_CONSTRAINT = "no_overlapping_active_blocks";

    private final JdbcClient jdbc;

    public JdbcScheduleBlockRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void create(ScheduleBlock block) {
        try {
            jdbc.sql("""
                            INSERT INTO schedule_blocks (id, specialist_id, block_type, start_at, end_at, reason,
                                                         status, created_by, created_at, updated_at)
                            VALUES (:id, :specialistId, :type, :startAt, :endAt, :reason,
                                    :status, :createdBy, :createdAt, :updatedAt)
                            """)
                    .param("id", block.id())
                    .param("specialistId", block.specialistId())
                    .param("type", block.type().name())
                    .param("startAt", utc(block.startAt()))
                    .param("endAt", utc(block.endAt()))
                    .param("reason", block.reason())
                    .param("status", block.status().name())
                    .param("createdBy", block.createdBy())
                    .param("createdAt", utc(block.createdAt()))
                    .param("updatedAt", utc(block.updatedAt()))
                    .update();
        } catch (DataIntegrityViolationException exception) {
            if (String.valueOf(exception.getMostSpecificCause().getMessage()).contains(OVERLAP_CONSTRAINT)) {
                throw new OverlappingBlockException(block.specialistId());
            }
            throw exception;
        }
    }

    @Override
    public void update(ScheduleBlock block) {
        int updated = jdbc.sql("""
                        UPDATE schedule_blocks
                        SET status = :status, released_at = :releasedAt, updated_at = :updatedAt
                        WHERE id = :id
                        """)
                .param("id", block.id())
                .param("status", block.status().name())
                .param("releasedAt", block.releasedAt() == null ? null : utc(block.releasedAt()))
                .param("updatedAt", utc(block.updatedAt()))
                .update();
        if (updated == 0) {
            throw new ScheduleBlockNotFoundException(block.id());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ScheduleBlock> findById(UUID id) {
        return jdbc.sql("""
                        SELECT id, specialist_id, block_type, start_at, end_at, reason, status, created_by,
                               released_at, created_at, updated_at
                        FROM schedule_blocks WHERE id = :id
                        """)
                .param("id", id)
                .query(JdbcScheduleBlockRepository::mapRow)
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleBlock> findBySpecialist(UUID specialistId, BlockStatus status) {
        return jdbc.sql("""
                        SELECT id, specialist_id, block_type, start_at, end_at, reason, status, created_by,
                               released_at, created_at, updated_at
                        FROM schedule_blocks
                        WHERE specialist_id = :specialistId AND (CAST(:status AS VARCHAR) IS NULL OR status = :status)
                        ORDER BY start_at, created_at
                        """)
                .param("specialistId", specialistId)
                .param("status", status == null ? null : status.name())
                .query(JdbcScheduleBlockRepository::mapRow)
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleBlock> findActiveOverlapping(UUID specialistId, Instant from, Instant to) {
        return jdbc.sql("""
                        SELECT id, specialist_id, block_type, start_at, end_at, reason, status, created_by,
                               released_at, created_at, updated_at
                        FROM schedule_blocks
                        WHERE specialist_id = :specialistId AND status = 'ACTIVE'
                          AND start_at < :to AND end_at > :from
                        ORDER BY start_at
                        """)
                .param("specialistId", specialistId)
                .param("from", utc(from))
                .param("to", utc(to))
                .query(JdbcScheduleBlockRepository::mapRow)
                .list();
    }

    private static ScheduleBlock mapRow(ResultSet rs, int rowNum) throws SQLException {
        OffsetDateTime releasedAt = rs.getObject("released_at", OffsetDateTime.class);
        return new ScheduleBlock(
                rs.getObject("id", UUID.class),
                rs.getObject("specialist_id", UUID.class),
                BlockType.valueOf(rs.getString("block_type")),
                rs.getObject("start_at", OffsetDateTime.class).toInstant(),
                rs.getObject("end_at", OffsetDateTime.class).toInstant(),
                rs.getString("reason"),
                BlockStatus.valueOf(rs.getString("status")),
                rs.getObject("created_by", UUID.class),
                releasedAt == null ? null : releasedAt.toInstant(),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
