package com.phat.common.context.provider;

/** Returns the authenticated actor ID, or null if unavailable. */
@FunctionalInterface
public interface CurrentUserProvider {
    String currentUserId();
}
