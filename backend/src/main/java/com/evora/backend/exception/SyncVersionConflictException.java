package com.evora.backend.exception;

/**
 * Thrown when an owner's {@code PATCH} or {@code DELETE} specifies an {@code expectedSyncVersion}
 * that does not match the current server {@code sync_version}.
 */
public class SyncVersionConflictException extends RuntimeException {

    private final String resourceType;
    private final long expectedSyncVersion;
    private final long currentSyncVersion;
    private final Object currentRecord;

    public SyncVersionConflictException(
            String resourceType, long expectedSyncVersion, long currentSyncVersion, Object currentRecord) {
        super("Resource sync version conflict: expected " + expectedSyncVersion
                + " but server is at " + currentSyncVersion + ".");
        this.resourceType = resourceType;
        this.expectedSyncVersion = expectedSyncVersion;
        this.currentSyncVersion = currentSyncVersion;
        this.currentRecord = currentRecord;
    }

    public String getResourceType() {
        return resourceType;
    }

    public long getExpectedSyncVersion() {
        return expectedSyncVersion;
    }

    public long getCurrentSyncVersion() {
        return currentSyncVersion;
    }

    public Object getCurrentRecord() {
        return currentRecord;
    }
}
