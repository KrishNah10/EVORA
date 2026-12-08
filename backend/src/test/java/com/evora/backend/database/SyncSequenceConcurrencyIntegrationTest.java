package com.evora.backend.database;

import static com.evora.backend.support.TestFixtures.connector;
import static com.evora.backend.support.TestFixtures.journey;
import static com.evora.backend.support.TestFixtures.profile;
import static com.evora.backend.support.TestFixtures.reading;
import static com.evora.backend.support.TestFixtures.route;
import static com.evora.backend.support.TestFixtures.session;
import static com.evora.backend.support.TestFixtures.spec;
import static com.evora.backend.support.TestFixtures.station;
import static com.evora.backend.support.TestFixtures.vehicle;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.ChargingSession;
import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.Journey;
import com.evora.backend.entity.JourneyRoute;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.repository.BatteryConsumptionRecordRepository;
import com.evora.backend.repository.ChargingConnectorRepository;
import com.evora.backend.repository.ChargingSessionRepository;
import com.evora.backend.repository.ChargingStationRepository;
import com.evora.backend.repository.JourneyRepository;
import com.evora.backend.repository.JourneyRouteRepository;
import com.evora.backend.repository.UserProfileRepository;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.support.AbstractPostgresIntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Concurrency, commit-order visibility, rollback-gap prevention, and durable tombstone proofs for
 * Flyway V8 per-user {@code change_seq} synchronization.
 */
class SyncSequenceConcurrencyIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired private UserProfileRepository profiles;
    @Autowired private VehicleBatterySpecRepository specs;
    @Autowired private VehicleRepository vehicles;
    @Autowired private ChargingStationRepository stations;
    @Autowired private ChargingConnectorRepository connectors;
    @Autowired private JourneyRepository journeys;
    @Autowired private JourneyRouteRepository routes;
    @Autowired private ChargingSessionRepository sessions;
    @Autowired private BatteryConsumptionRecordRepository readings;
    @Autowired private PlatformTransactionManager txManager;
    @Autowired private JdbcTemplate jdbc;

    private UUID sharedSpecId;

    @BeforeEach
    void setUp() {
        sharedSpecId = specs.save(spec()).getId();
    }

    @Test
    void concurrentWritesForSameUserSerializeUntilCommitAndKeepStrictCursorVisibility() throws Exception {
        UUID userA = UUID.randomUUID();
        profiles.saveAndFlush(profile(userA));

        UUID vehicle1Id = UUID.randomUUID();
        UUID vehicle2Id = UUID.randomUUID();
        CountDownLatch tx1AllocatedLock = new CountDownLatch(1);
        CountDownLatch tx2Started = new CountDownLatch(1);
        CountDownLatch releaseTx1 = new CountDownLatch(1);
        AtomicLong tx1CommittedAt = new AtomicLong();
        AtomicLong tx2CompletedAt = new AtomicLong();

        TransactionTemplate txTemplate = new TransactionTemplate(txManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Long> f1 = pool.submit(() -> txTemplate.execute(status -> {
                vehicles.saveAndFlush(withId(vehicle1Id, userA));
                tx1AllocatedLock.countDown();
                try {
                    assertThat(releaseTx1.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                long seq = jdbc.queryForObject(
                        "SELECT change_seq FROM evora.vehicles WHERE id = ?", Long.class, vehicle1Id);
                return seq;
            }));

            assertThat(tx1AllocatedLock.await(5, TimeUnit.SECONDS)).isTrue();

            Future<Long> f2 = pool.submit(() -> {
                tx2Started.countDown();
                Long seq = txTemplate.execute(status -> {
                    Vehicle v2 = withId(vehicle2Id, userA);
                    vehicles.saveAndFlush(v2);
                    return v2.getChangeSeq();
                });
                tx2CompletedAt.set(System.nanoTime());
                return seq;
            });

            assertThat(tx2Started.await(5, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(150);

            // While tx1 holds user_sync_state lock uncommitted, tx2 must remain blocked: cursor sees ONLY seq=1,
            // never seq=3 jumping ahead of uncommitted seq=2.
            assertThat(f2.isDone()).isFalse();
            List<Long> visibleWhileOpen = jdbc.queryForList(
                    "SELECT change_seq FROM evora.sync_change_log WHERE user_id = ? ORDER BY change_seq ASC",
                    Long.class, userA);
            assertThat(visibleWhileOpen).containsExactly(1L);

            tx1CommittedAt.set(System.nanoTime());
            releaseTx1.countDown();

            Long seq1 = f1.get(5, TimeUnit.SECONDS);
            Long seq2 = f2.get(5, TimeUnit.SECONDS);

            assertThat(seq1).isEqualTo(2L);
            assertThat(seq2).isEqualTo(3L);
            assertThat(tx2CompletedAt.get()).isGreaterThanOrEqualTo(tx1CommittedAt.get());

            List<Long> finalSeqs = jdbc.queryForList(
                    "SELECT change_seq FROM evora.sync_change_log WHERE user_id = ? ORDER BY change_seq ASC",
                    Long.class, userA);
            assertThat(finalSeqs).containsExactly(1L, 2L, 3L);
            assertThat(jdbc.queryForObject(
                    "SELECT last_change_seq FROM evora.user_sync_state WHERE user_id = ?", Long.class, userA))
                    .isEqualTo(3L);
        }
    }

    @Test
    void rolledBackTransactionLeavesZeroGapsInPerUserChangeSeq() throws Exception {
        UUID userA = UUID.randomUUID();
        profiles.saveAndFlush(profile(userA));

        UUID rolledBackVehicleId = UUID.randomUUID();
        UUID committedVehicleId = UUID.randomUUID();
        CountDownLatch tx1Locked = new CountDownLatch(1);
        CountDownLatch releaseTx1Rollback = new CountDownLatch(1);

        TransactionTemplate txTemplate = new TransactionTemplate(txManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<?> failed = pool.submit(() -> assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
                vehicles.saveAndFlush(withId(rolledBackVehicleId, userA));
                tx1Locked.countDown();
                try {
                    assertThat(releaseTx1Rollback.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                throw new IllegalStateException("simulated failure forcing rollback");
            })).isInstanceOf(IllegalStateException.class));

            assertThat(tx1Locked.await(5, TimeUnit.SECONDS)).isTrue();

            Future<Long> committed = pool.submit(() -> txTemplate.execute(status -> {
                Vehicle v = withId(committedVehicleId, userA);
                vehicles.saveAndFlush(v);
                return v.getChangeSeq();
            }));

            Thread.sleep(100);
            assertThat(committed.isDone()).isFalse();
            releaseTx1Rollback.countDown();

            failed.get(5, TimeUnit.SECONDS);
            Long assignedSeq = committed.get(5, TimeUnit.SECONDS);

            // Because tx1 rolled back, tx2 receives seq=2 with zero gap.
            assertThat(assignedSeq).isEqualTo(2L);
            assertThat(jdbc.queryForList(
                    "SELECT change_seq FROM evora.sync_change_log WHERE user_id = ? ORDER BY change_seq ASC",
                    Long.class, userA)).containsExactly(1L, 2L);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM evora.vehicles WHERE id = ?", Long.class, rolledBackVehicleId)).isZero();
        }
    }

    @Test
    void distinctUsersDoNotBlockEachOtherUnderConcurrentLoad() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        profiles.saveAndFlush(profile(userA));
        profiles.saveAndFlush(profile(userB));

        CountDownLatch userALocked = new CountDownLatch(1);
        CountDownLatch releaseUserA = new CountDownLatch(1);
        TransactionTemplate txTemplate = new TransactionTemplate(txManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Long> fA = pool.submit(() -> txTemplate.execute(status -> {
                Vehicle vA = vehicles.saveAndFlush(vehicle(userA, sharedSpecId));
                userALocked.countDown();
                try {
                    assertThat(releaseUserA.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                return vA.getChangeSeq();
            }));

            assertThat(userALocked.await(5, TimeUnit.SECONDS)).isTrue();

            // User B commits immediately even while User A holds its own lock open.
            Future<Long> fB = pool.submit(() -> txTemplate.execute(status -> {
                Vehicle vB = vehicles.saveAndFlush(vehicle(userB, sharedSpecId));
                return vB.getChangeSeq();
            }));

            assertThat(fB.get(2, TimeUnit.SECONDS)).isEqualTo(2L);
            releaseUserA.countDown();
            assertThat(fA.get(5, TimeUnit.SECONDS)).isEqualTo(2L);
        }
    }

    @Test
    void allSixUserTablesAndSoftDeleteTombstonesWriteDurableOrderedSyncEvents() {
        UUID user = UUID.randomUUID();
        profiles.saveAndFlush(profile(user));

        Vehicle v = vehicles.saveAndFlush(vehicle(user, sharedSpecId));
        Journey j = journeys.saveAndFlush(journey(user, v.getId()));
        JourneyRoute r = routes.saveAndFlush(route(j.getId(), 1));
        ChargingStation s = stations.saveAndFlush(station());
        ChargingConnector c = connectors.saveAndFlush(connector(s.getId(), "C1"));
        ChargingSession cs = session(user, v.getId());
        cs.setJourneyId(j.getId());
        cs.setStationId(s.getId());
        cs.setConnectorId(c.getId());
        sessions.saveAndFlush(cs);
        readings.saveAndFlush(reading(user, v.getId(), Instant.now(), "72.00"));

        // Soft-delete vehicle & delete shared station (cascading SET NULL to charging session).
        Vehicle vUpdate = vehicles.findByIdAndUserIdAndDeletedAtIsNull(v.getId(), user).orElseThrow();
        vUpdate.setDeletedAt(Instant.now());
        vUpdate.setSyncVersion(vUpdate.getSyncVersion() + 1);
        vehicles.saveAndFlush(vUpdate);
        jdbc.update("DELETE FROM evora.charging_stations WHERE id = ?", s.getId());

        List<String> logTypes = jdbc.queryForList(
                "SELECT entity_type || ':' || operation || ':' || deleted::text FROM evora.sync_change_log "
                        + "WHERE user_id = ? ORDER BY change_seq ASC",
                String.class, user);
        assertThat(logTypes).startsWith(
                "USER_PROFILE:UPSERT:false",
                "VEHICLE:UPSERT:false",
                "JOURNEY:UPSERT:false",
                "JOURNEY_ROUTE:UPSERT:false",
                "CHARGING_SESSION:UPSERT:false",
                "BATTERY_RECORD:UPSERT:false",
                "VEHICLE:DELETE:true");
        assertThat(logTypes.stream().filter(entry -> entry.startsWith("CHARGING_SESSION:UPSERT:false")).count())
                .isGreaterThanOrEqualTo(2L);

        List<Long> seqs = jdbc.queryForList(
                "SELECT change_seq FROM evora.sync_change_log WHERE user_id = ? ORDER BY change_seq ASC",
                Long.class, user);
        for (int i = 0; i < seqs.size(); i++) {
            assertThat(seqs.get(i)).isEqualTo((long) i + 1);
        }
    }

    @Test
    void physicalJourneyDeleteCascadesRouteTombstonesViaStashedUserContext() {
        UUID user = UUID.randomUUID();
        profiles.saveAndFlush(profile(user));
        Vehicle v = vehicles.saveAndFlush(vehicle(user, sharedSpecId));
        Journey j = journeys.saveAndFlush(journey(user, v.getId()));
        JourneyRoute r = routes.saveAndFlush(route(j.getId(), 1));

        jdbc.update("DELETE FROM evora.journeys WHERE id = ?", j.getId());

        List<String> logTypes = jdbc.queryForList(
                "SELECT entity_type || ':' || entity_id::text || ':' || operation || ':' || deleted::text "
                        + "FROM evora.sync_change_log WHERE user_id = ? ORDER BY change_seq ASC",
                String.class, user);
        assertThat(logTypes).containsExactly(
                "USER_PROFILE:" + user + ":UPSERT:false",
                "VEHICLE:" + v.getId() + ":UPSERT:false",
                "JOURNEY:" + j.getId() + ":UPSERT:false",
                "JOURNEY_ROUTE:" + r.getId() + ":UPSERT:false",
                "JOURNEY:" + j.getId() + ":DELETE:true",
                "JOURNEY_ROUTE:" + r.getId() + ":DELETE:true");
    }

    private Vehicle withId(UUID id, UUID userId) {
        Vehicle v = new Vehicle(id);
        v.setUserId(userId);
        v.setBatterySpecId(sharedSpecId);
        v.setNickname("EV-" + id.toString().substring(0, 6));
        return v;
    }
}
