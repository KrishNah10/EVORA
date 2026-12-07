package com.evora.backend.repository;

import com.evora.backend.entity.SyncChangeLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Owner-scoped read access to durable incremental sync events ({@code evora.sync_change_log}). */
public interface SyncChangeLogRepository extends Repository<SyncChangeLog, SyncChangeLog.SyncChangeLogId> {

    @Query("""
            select e from SyncChangeLog e
            where e.userId = :userId and e.changeSeq > :cursor
            order by e.changeSeq asc
            """)
    List<SyncChangeLog> findChangesAfter(@Param("userId") UUID userId, @Param("cursor") long cursor, Limit limit);
}
