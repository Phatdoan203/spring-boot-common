package com.phat.common.persistence;

import com.phat.common.response.PageResponse;

import java.util.Optional;

public interface BaseRepository<T, ID> {
    Optional<T> findById(ID id);
    PageResponse<T> findPage(int page, int size);
    T insert(T entity);
    T update(ID id, T entity);
    default void checkUpdateVersion(T current, Object expectedVersion) {}
    boolean remove(ID id);
}
