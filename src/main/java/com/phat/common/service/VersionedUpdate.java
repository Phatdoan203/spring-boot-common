package com.phat.common.service;

/** Implement on an update DTO using the same version type as the JPA entity. */
public interface VersionedUpdate {
    Object version();
}
