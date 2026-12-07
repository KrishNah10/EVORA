package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * Base for records the mobile client can mutate offline and later synchronise.
 * <p>
 * {@code sync_version} is an explicit resource version managed by Phase 4 optimistic concurrency control;
 * {@code change_seq} is assigned atomically by PostgreSQL triggers using the per-user locked counter row.
 */
@MappedSuperclass
public abstract class SyncableEntity extends BaseEntity {

    @Column(name = "sync_version", nullable = false)
    private long syncVersion = 1L;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "change_seq", nullable = false, insertable = false, updatable = false)
    private long changeSeq;

    @Column(name = "client_updated_at")
    private Instant clientUpdatedAt;

    protected SyncableEntity() {
        // for JPA
    }

    protected SyncableEntity(UUID id) {
        super(id);
    }

    public long getSyncVersion() {
        return syncVersion;
    }

    public void setSyncVersion(long syncVersion) {
        this.syncVersion = syncVersion;
    }

    public long getChangeSeq() {
        return changeSeq;
    }

    public Instant getClientUpdatedAt() {
        return clientUpdatedAt;
    }

    public void setClientUpdatedAt(Instant clientUpdatedAt) {
        this.clientUpdatedAt = clientUpdatedAt;
    }
}
