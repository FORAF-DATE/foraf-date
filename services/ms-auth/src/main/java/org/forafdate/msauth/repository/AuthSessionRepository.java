package org.forafdate.msauth.repository;

import java.util.Optional;
import java.util.UUID;
import org.forafdate.msauth.model.AuthSessionEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionRepository extends JpaRepository<AuthSessionEntity, UUID> {
    @EntityGraph(attributePaths = "user")
    Optional<AuthSessionEntity> findByTokenHash(String tokenHash);

    @Query("select session from AuthSessionEntity session join fetch session.user where session.id = :id")
    Optional<AuthSessionEntity> findWithUserById(@Param("id") UUID id);
}
