package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Per-user monotonic sync sequence counter row ({@code evora.user_sync_state}).
 * Database triggers and write services lock this row with {@code FOR UPDATE} until transaction commit.
 */
@Entity
@Table(name = "user_sync_state", schema = "evora")
public class UserSyncState {

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "last_change_seq", nullable = false)
    private long lastChangeSeq;

    @Column(name = "min_available_change_seq", nullable = false)
    private long minAvailableChangeSeq = 1L;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserSyncState() {
        // for JPA
    }

    public UUID getUserId() {
        return userId;
    }

    public long getLastChangeSeq() {
        return lastChangeSeq;
    }

    public long getMinAvailableChangeSeq() {
        return minAvailableChangeSeq;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
