package org.forafdate.msauth.repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import org.forafdate.msauth.model.AuthSessionEntity;
import org.forafdate.msauth.account.Role;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionRepository extends JpaRepository<AuthSessionEntity, UUID> {
    @EntityGraph(attributePaths = "user")
    Optional<AuthSessionEntity> findByTokenHash(String tokenHash);

    @Query("select session from AuthSessionEntity session join fetch session.user where session.id = :id")
    Optional<AuthSessionEntity> findWithUserById(@Param("id") UUID id);

    /** The usernames of the staff accounts that have a session that is still open. */
    @Query("select distinct session.user.username from AuthSessionEntity session "
            + "where session.revokedAt is null and session.expiresAt > :now and session.user.role <> :excluded")
    List<String> findUsernamesWithOpenSessionsExcluding(@Param("now") OffsetDateTime now,
                                                       @Param("excluded") Role excluded);

    /** Closes the sessions of the account that are still open and were opened before the given moment. */
    @Modifying
    @Query("update AuthSessionEntity session set session.revokedAt = :revokedAt "
            + "where session.user.id = :userId and session.revokedAt is null and session.createdAt < :createdBefore")
    int revokeOpenSessionsCreatedBefore(@Param("userId") UUID userId, @Param("revokedAt") OffsetDateTime revokedAt,
                                        @Param("createdBefore") OffsetDateTime createdBefore);

    /** Closes every session of the account that is still open. */
    @Modifying
    @Query("update AuthSessionEntity session set session.revokedAt = :revokedAt "
            + "where session.user.id = :userId and session.revokedAt is null")
    int revokeOpenSessions(@Param("userId") UUID userId, @Param("revokedAt") OffsetDateTime revokedAt);
}
