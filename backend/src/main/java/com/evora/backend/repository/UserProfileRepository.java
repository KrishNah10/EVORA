package com.evora.backend.repository;

import com.evora.backend.entity.UserProfile;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Profiles are keyed by the authenticated user id (JWT {@code sub}), so lookups by id are
 * inherently owner-scoped. Only the operations the application needs are exposed.
 */
public interface UserProfileRepository extends Repository<UserProfile, UUID> {

    Optional<UserProfile> findById(UUID authenticatedUserId);

    boolean existsById(UUID authenticatedUserId);

    <S extends UserProfile> S save(S profile);

    <S extends UserProfile> S saveAndFlush(S profile);

    /**
     * Creates the profile on first sign-in. {@code ON CONFLICT DO NOTHING} makes concurrent first requests
     * from the same user safe: exactly one insert wins and the others are no-ops. A subject whose account was
     * deleted ({@code evora.deleted_accounts}) never gets a profile again. Call {@link #lockSubject} first in the
     * same transaction so the tombstone check cannot race an account deletion.
     *
     * @return number of rows inserted (0 when the profile already existed or the account was deleted)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = "INSERT INTO evora.user_profiles (id, display_name) "
            + "SELECT :id, :displayName WHERE NOT EXISTS "
            + "(SELECT 1 FROM evora.deleted_accounts d WHERE d.subject_id = :id) "
            + "ON CONFLICT (id) DO NOTHING")
    int insertIfAbsent(@Param("id") UUID authenticatedUserId, @Param("displayName") String displayName);

    /**
     * Serializes profile creation and account deletion for one subject: a transaction-scoped advisory lock,
     * released at commit or rollback. Statements after it see everything committed before the lock was granted.
     */
    @Query(nativeQuery = true, value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock("
            + "hashtextextended('evora.user_profiles:' || CAST(:id AS text), 0))) AS locked")
    int lockSubject(@Param("id") UUID authenticatedUserId);

    /**
     * Erases the profile. Every user-owned table references {@code user_profiles} with {@code ON DELETE CASCADE}
     * (Flyway V2, V4, V5), so this removes vehicles, journeys, routes, charging sessions and battery readings.
     *
     * @return number of profiles deleted (0 when none existed)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = "DELETE FROM evora.user_profiles WHERE id = :id")
    int deleteProfile(@Param("id") UUID authenticatedUserId);
}
