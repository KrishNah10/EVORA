package com.evora.backend.dto.profile;

import java.time.Instant;

/**
 * Result of {@code DELETE /api/v1/me}. EVORA data and the sign-in account are deleted by two separate systems,
 * and the response reports each one truthfully.
 *
 * @param evoraDataDeleted       always {@code true}: the profile and all user-owned records are erased
 * @param deletedAt              when the EVORA data was erased (the same value for a repeated request)
 * @param identityAccountDeleted always {@code false}: the API cannot delete the Keycloak account. The client
 *                               completes that step with the {@code identityAccountAction} below
 * @param identityAccountAction  the Keycloak application-initiated action that deletes the sign-in account
 *                               ({@code kc_action=delete_account} on an authorization request)
 */
public record AccountDeletionResponse(
        boolean evoraDataDeleted,
        Instant deletedAt,
        boolean identityAccountDeleted,
        String identityAccountAction) {

    public static final String KEYCLOAK_DELETE_ACCOUNT_ACTION = "delete_account";

    public static AccountDeletionResponse erased(Instant deletedAt) {
        return new AccountDeletionResponse(true, deletedAt, false, KEYCLOAK_DELETE_ACCOUNT_ACTION);
    }
}
