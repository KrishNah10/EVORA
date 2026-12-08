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

    /**
     * Transaction-scoped advisory lock on a client-supplied resource ID so concurrent duplicate
     * {@code POST} requests serialize cleanly into {@code 201 Created} + {@code 200 Idempotent-Replay}.
     */
    @Query(nativeQuery = true, value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock("
            + "hashtextextended('evora.create:' || CAST(:id AS text), 0))) AS locked")
    int lockCreateId(@Param("id") UUID resourceId);
}
