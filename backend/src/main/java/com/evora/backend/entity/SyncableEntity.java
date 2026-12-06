package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import java.util.UUID;

/**
 * Base for records the mobile client can mutate offline and later synchronise.
 * <p>
 * {@code sync_version} is a plain column (starting at {@code 1}) rather than a JPA {@code @Version}:
 * conflict-resolution rules belong to the Phase 4 sync protocol, which will own how it is advanced.
 */
@MappedSuperclass
public abstract class SyncableEntity extends BaseEntity {

    @Column(name = "sync_version", nullable = false)
    private long syncVersion = 1L;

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

    public Instant getClientUpdatedAt() {
        return clientUpdatedAt;
    }

    public void setClientUpdatedAt(Instant clientUpdatedAt) {
        this.clientUpdatedAt = clientUpdatedAt;
    }
}
