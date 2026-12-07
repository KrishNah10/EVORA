package com.evora.backend.repository;

import com.evora.backend.entity.JourneyRoute;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Routes are owned through their journey, so every read joins the owning journey and checks
 * {@code userId}.
 */
public interface JourneyRouteRepository extends Repository<JourneyRoute, UUID> {

    @Query("""
            select r from JourneyRoute r
            where r.journeyId = :journeyId and r.deletedAt is null
              and exists (select 1 from Journey j
                          where j.id = r.journeyId and j.userId = :userId and j.deletedAt is null)
            order by r.routeVersion asc
            """)
    List<JourneyRoute> findAllOwnedByJourney(@Param("userId") UUID userId, @Param("journeyId") UUID journeyId);

    @Query("""
            select r from JourneyRoute r
            where r.journeyId = :journeyId and r.selected = true and r.deletedAt is null
              and exists (select 1 from Journey j
                          where j.id = r.journeyId and j.userId = :userId and j.deletedAt is null)
            """)
    Optional<JourneyRoute> findSelectedOwnedByJourney(@Param("userId") UUID userId, @Param("journeyId") UUID journeyId);

    @Query("""
            select r from JourneyRoute r
            where r.id = :routeId and r.journeyId = :journeyId and r.deletedAt is null
              and exists (select 1 from Journey j
                          where j.id = r.journeyId and j.userId = :userId and j.deletedAt is null)
            """)
    Optional<JourneyRoute> findOwnedById(
            @Param("userId") UUID userId, @Param("journeyId") UUID journeyId, @Param("routeId") UUID routeId);

    @Query("""
            select r from JourneyRoute r
            where r.id = :routeId
              and exists (select 1 from Journey j where j.id = r.journeyId and j.userId = :userId)
            """)
    Optional<JourneyRoute> findOwnedAnyStateById(@Param("userId") UUID userId, @Param("routeId") UUID routeId);

    @Query("""
            select r from JourneyRoute r
            where r.id in :ids
              and exists (select 1 from Journey j where j.id = r.journeyId and j.userId = :userId)
            """)
    List<JourneyRoute> findAllOwnedByIdIn(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);

    boolean existsById(UUID id);

    /**
     * Highest route version ever used by the caller's journey, soft-deleted routes included (the unique
     * constraint {@code (journey_id, route_version)} covers them too); 0 when there is none.
     */
    @Query("""
            select coalesce(max(r.routeVersion), 0) from JourneyRoute r
            where r.journeyId = :journeyId
              and exists (select 1 from Journey j where j.id = r.journeyId and j.userId = :userId)
            """)
    int findMaxOwnedRouteVersion(@Param("userId") UUID userId, @Param("journeyId") UUID journeyId);

    <S extends JourneyRoute> S save(S route);

    <S extends JourneyRoute> S saveAndFlush(S route);
}
