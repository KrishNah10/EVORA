package com.evora.backend.repository;

import com.evora.backend.entity.UserProfile;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * Profiles are keyed by the authenticated Supabase user id (JWT {@code sub}), so lookups by id are
 * inherently owner-scoped. Only the operations the application needs are exposed.
 */
public interface UserProfileRepository extends Repository<UserProfile, UUID> {

    Optional<UserProfile> findById(UUID authenticatedUserId);

    boolean existsById(UUID authenticatedUserId);

    <S extends UserProfile> S save(S profile);

    <S extends UserProfile> S saveAndFlush(S profile);
}
