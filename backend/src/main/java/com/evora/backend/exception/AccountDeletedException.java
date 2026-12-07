package com.evora.backend.exception;

/**
 * The caller's EVORA account was deleted. A token issued before the deletion stays cryptographically valid
 * until it expires, so every request from that subject is refused (403) instead of recreating the profile.
 */
public class AccountDeletedException extends RuntimeException {

    public AccountDeletedException() {
        super("This account has been deleted.");
    }
}
