package com.evora.backend.entity;

import com.evora.backend.entity.enums.SyncEntityType;
import com.evora.backend.entity.enums.SyncOperation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Append-only durable incremental sync feed row ({@code evora.sync_change_log}), written atomically by
 * PostgreSQL triggers inside the mutating transaction.
 */
@Entity
@Table(name = "sync_change_log", schema = "evora")
@IdClass(SyncChangeLog.SyncChangeLogId.class)
public class SyncChangeLog {

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Id
    @Column(name = "change_seq", nullable = false, updatable = false)
    private long changeSeq;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false, length = 32, updatable = false)
    private SyncEntityType entityType;

    @Column(name = "entity_id", nullable = false, updatable = false)
    private UUID entityId;

    @Column(name = "parent_id", updatable = false)
    private UUID parentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation", nullable = false, length = 16, updatable = false)
    private SyncOperation operation;

    @Column(name = "sync_version", nullable = false, updatable = false)
    private long syncVersion;

    @Column(name = "deleted", nullable = false, updatable = false)
    private boolean deleted;

    @Column(name = "deleted_at", updatable = false)
    private Instant deletedAt;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected SyncChangeLog() {
        // for JPA
    }

    public UUID getUserId() {
        return userId;
    }

    public long getChangeSeq() {
        return changeSeq;
    }

    public SyncEntityType getEntityType() {
        return entityType;
    }

    public UUID getEntityId() {
        return entityId;
    }

    public UUID getParentId() {
        return parentId;
    }

    public SyncOperation getOperation() {
        return operation;
    }

    public long getSyncVersion() {
        return syncVersion;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public static final class SyncChangeLogId implements Serializable {
        private UUID userId;
        private long changeSeq;

        public SyncChangeLogId() {
        }

        public SyncChangeLogId(UUID userId, long changeSeq) {
            this.userId = userId;
            this.changeSeq = changeSeq;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof SyncChangeLogId that)) {
                return false;
            }
            return changeSeq == that.changeSeq && Objects.equals(userId, that.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, changeSeq);
        }
    }
}
