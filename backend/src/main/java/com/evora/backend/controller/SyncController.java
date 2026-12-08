package com.evora.backend.controller;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.sync.SyncChangesResponse;
import com.evora.backend.security.AuthenticatedUser;
import com.evora.backend.service.SyncService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Incremental offline synchronization endpoint scoped to the authenticated caller. */
@RestController
@DatabaseBacked
@RequestMapping("/api/v1/sync")
public class SyncController {

    private final SyncService syncService;

    public SyncController(SyncService syncService) {
        this.syncService = syncService;
    }

    @GetMapping("/changes")
    public SyncChangesResponse changes(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") long cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return syncService.pullChanges(AuthenticatedUser.from(jwt), cursor, limit);
    }
}
