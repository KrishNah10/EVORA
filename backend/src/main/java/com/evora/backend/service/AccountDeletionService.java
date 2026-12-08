package com.evora.backend.service;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.profile.AccountDeletionResponse;
import com.evora.backend.entity.DeletedAccount;
import com.evora.backend.repository.DeletedAccountRepository;
import com.evora.backend.repository.UserProfileRepository;
import com.evora.backend.repository.UserSyncStateRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Erases the caller's EVORA data (decision D2, {@code docs/ACCOUNT_DELETION.md}).
 * <p>
 * One transaction deletes the profile, which cascades to every user-owned table, and records a tombstone for
 * the token subject. Either both happen or neither does. The Keycloak sign-in account is a separate system:
 * the client deletes it afterwards with Keycloak's {@code delete_account} action, so the API needs no
 * administrative credentials.
 */
@Service
@DatabaseBacked
public class AccountDeletionService {

    private static final Logger LOG = LoggerFactory.getLogger(AccountDeletionService.class);

    private final UserProfileRepository profiles;
    private final UserSyncStateRepository syncStates;
    private final DeletedAccountRepository deletedAccounts;

    public AccountDeletionService(
            UserProfileRepository profiles,
            UserSyncStateRepository syncStates,
            DeletedAccountRepository deletedAccounts) {
        this.profiles = profiles;
        this.syncStates = syncStates;
        this.deletedAccounts = deletedAccounts;
    }

    /** Idempotent: a repeated request reports the original deletion and changes nothing. */
    @Transactional
    public AccountDeletionResponse deleteAccount(AuthenticatedUser user) {
        profiles.lockSubject(user.id());
        syncStates.lockForUpdate(user.id());
        int deletedProfiles = profiles.deleteProfile(user.id());
        int newTombstones = deletedAccounts.insertIfAbsent(user.id());
        DeletedAccount tombstone = deletedAccounts.findById(user.id()).orElseThrow();
        if (newTombstones == 1) {
            // Subject id only: it is an opaque identifier, never a name or e-mail address.
            LOG.info("EVORA account data erased (subject {}, profile existed: {})", user.id(), deletedProfiles == 1);
        }
        return AccountDeletionResponse.erased(tombstone.getDeletedAt());
    }

    @Transactional(readOnly = true)
    public boolean isDeleted(UUID subjectId) {
        return deletedAccounts.existsById(subjectId);
    }
}
