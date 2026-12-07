package com.evora.backend.repository;

import com.evora.backend.entity.UserSyncState;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Owner-scoped access and serialization lock over {@code evora.user_sync_state}. */
public interface UserSyncStateRepository extends Repository<UserSyncState, UUID> {

    Optional<UserSyncState> findByUserId(UUID userId);

    /**
     * Acquires an exclusive row lock on the user's sync counter row until transaction commit/rollback,
     * preserving canonical lock ordering before updating owned entities.
     */
    @Query(nativeQuery = true, value = "SELECT last_change_seq FROM evora.user_sync_state WHERE user_id = :userId FOR UPDATE")
    Optional<Long> lockForUpdate(@Param("userId") UUID userId);
}
