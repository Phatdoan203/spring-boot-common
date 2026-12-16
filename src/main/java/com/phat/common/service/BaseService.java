package com.phat.common.service;

import com.phat.common.core.exception.ResourceNotFoundException;
import com.phat.common.persistence.BaseRepository;
import com.phat.common.persistence.pagination.PageLimits;
import com.phat.common.response.PageResponse;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Transactional(readOnly = true)
public abstract class BaseService<T, ID, Create, Update, View> {
    private final BaseRepository<T, ID> repository;

    protected BaseService(BaseRepository<T, ID> repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    protected abstract T createEntity(Create request);
    protected abstract T updateEntity(T current, Update request);
    protected abstract View toResponse(T entity);

    protected Object expectedVersion(Update request) {
        return request instanceof VersionedUpdate versioned ? versioned.version() : null;
    }

    protected T requireEntity(ID id) {
        return repository.findById(id).orElseThrow(ResourceNotFoundException::new);
    }

    public View get(ID id) {
        return toResponse(requireEntity(id));
    }

    public PageResponse<View> list(int page, int size) {
        PageLimits.offset(page, size);
        return repository.findPage(page, size).map(this::toResponse);
    }

    @Transactional
    public View create(Create request) {
        return toResponse(repository.insert(createEntity(request)));
    }

    @Transactional
    public View update(ID id, Update request) {
        T current = requireEntity(id);
        repository.checkUpdateVersion(current, expectedVersion(request));
        return toResponse(repository.update(id, updateEntity(current, request)));
    }

    @Transactional
    public void delete(ID id) {
        if (!repository.remove(id)) throw new ResourceNotFoundException();
    }
}
