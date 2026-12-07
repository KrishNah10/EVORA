package com.evora.backend.repository;

import com.evora.backend.entity.DeletedAccount;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Account-deletion tombstones, keyed by identity-provider subject. */
public interface DeletedAccountRepository extends Repository<DeletedAccount, UUID> {

    boolean existsById(UUID subjectId);

    Optional<DeletedAccount> findById(UUID subjectId);

    /** Records the deletion; a repeated request for the same subject is a no-op. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = "INSERT INTO evora.deleted_accounts (subject_id) VALUES (:subjectId) "
            + "ON CONFLICT (subject_id) DO NOTHING")
    int insertIfAbsent(@Param("subjectId") UUID subjectId);
}
