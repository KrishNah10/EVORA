package com.evora.backend.repository;

import com.evora.backend.entity.UserProfile;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Profiles are keyed by the authenticated Supabase user id (JWT {@code sub}), so lookups by id are
 * inherently owner-scoped. Only the operations the application needs are exposed.
 */
public interface UserProfileRepository extends Repository<UserProfile, UUID> {

    Optional<UserProfile> findById(UUID authenticatedUserId);

    boolean existsById(UUID authenticatedUserId);

    <S extends UserProfile> S save(S profile);

    <S extends UserProfile> S saveAndFlush(S profile);

    /**
     * Creates the profile on first sign-in. {@code ON CONFLICT DO NOTHING} makes concurrent first requests
     * from the same user safe: exactly one insert wins and the others are no-ops.
     *
     * @return number of rows inserted (0 when the profile already existed)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = "INSERT INTO evora.user_profiles (id, display_name) "
            + "VALUES (:id, :displayName) ON CONFLICT (id) DO NOTHING")
    int insertIfAbsent(@Param("id") UUID authenticatedUserId, @Param("displayName") String displayName);
}
