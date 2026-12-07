package com.evora.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Tombstone for an identity-provider subject whose EVORA data was erased (Flyway V6).
 * <p>
 * Holds only the opaque subject id: it stops an access token issued before the deletion from recreating the
 * profile or reaching any data, and it is documented as retained data in {@code docs/ACCOUNT_DELETION.md}.
 */
@Entity
@Table(name = "deleted_accounts", schema = "evora")
public class DeletedAccount implements Persistable<UUID> {

    @Id
    @Column(name = "subject_id", nullable = false, updatable = false)
    private UUID subjectId;

    @Column(name = "deleted_at", nullable = false, updatable = false)
    private Instant deletedAt;

    @Transient
    private boolean newEntity = true;

    protected DeletedAccount() {
        // for JPA
    }

    public DeletedAccount(UUID subjectId) {
        this.subjectId = Objects.requireNonNull(subjectId, "subjectId");
        this.deletedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    @Override
    public UUID getId() {
        return subjectId;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        newEntity = false;
    }
}
