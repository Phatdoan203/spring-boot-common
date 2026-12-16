package com.phat.common.persistence.auditing;

import java.util.Objects;

import com.phat.common.context.provider.CurrentUserProvider;
import org.springframework.data.domain.AuditorAware;

import java.util.Optional;

public final class CurrentUserAuditor implements AuditorAware<String> {
    private final CurrentUserProvider users;

    public CurrentUserAuditor(CurrentUserProvider users) {
        this.users = users;
    }

    public CurrentUserProvider getUsers() {
        return users;
    }

    public CurrentUserProvider users() {
        return users;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof CurrentUserAuditor other
                && Objects.equals(users, other.users);
    }

    @Override
    public int hashCode() {
        return Objects.hash(users);
    }

    @Override
    public String toString() {
        return "CurrentUserAuditor[users=" + users
                + "]";
    }

    @Override
    public Optional<String> getCurrentAuditor() {
        return Optional.ofNullable(users.currentUserId()).filter(id -> !id.isBlank());
    }
}
