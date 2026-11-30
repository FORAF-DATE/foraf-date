package org.forafdate.msauth.repository;

import java.util.Optional;
import java.util.UUID;
import org.forafdate.msauth.model.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {
    boolean existsByUsername(String username);

    Optional<UserEntity> findByUsername(String username);

    long countByUsername(String username);
}
