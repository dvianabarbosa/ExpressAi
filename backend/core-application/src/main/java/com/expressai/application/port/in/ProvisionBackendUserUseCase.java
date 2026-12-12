package com.expressai.application.port.in;

import com.expressai.domain.entity.User;
import com.expressai.domain.valuetype.Email;

/**
 * Resolves the backend account for an already-authenticated email, creating it on first sight.
 *
 * <p>The frontend (NextAuth) keeps its own identity store; the backend keeps its own {@code users}
 * table for bots, billing, and metering. This bridges the two: when a request arrives that the
 * frontend has already authenticated (trusted internal token + the user's email) for someone the
 * backend has never seen, we mirror them into the backend so they can be billed and metered with no
 * separate sync job. Email is the join key between the two stores.
 */
public interface ProvisionBackendUserUseCase {

  User ensureExists(Email email);
}
