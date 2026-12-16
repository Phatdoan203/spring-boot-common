package com.phat.common.service;

import com.phat.common.persistence.BaseRepository;
import com.phat.common.redis.CacheService;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/** Opt-in caching for individual DTOs. Keep tenant and authorization boundaries in the key. */
public abstract class CachedBaseService<T, ID, Create, Update, View>
        extends BaseService<T, ID, Create, Update, View> {
    private final CacheService cache;
    private final String region;
    private final Class<View> viewType;

    protected CachedBaseService(BaseRepository<T, ID> repository, CacheService cache,
                                String region, Class<View> viewType) {
        super(repository);
        this.cache = Objects.requireNonNull(cache);
        this.region = Objects.requireNonNull(region);
        this.viewType = Objects.requireNonNull(viewType);
    }

    protected abstract String cacheKey(ID id);
    protected abstract ID idOf(View view);

    @Override
    @Transactional(readOnly = true)
    public View get(ID id) {
        return cache.getOrLoad(region, cacheKey(id), viewType, () -> super.get(id));
    }

    @Override
    @Transactional
    public View create(Create request) {
        View result = super.create(request);
        cache.evict(region, cacheKey(idOf(result)));
        return result;
    }

    @Override
    @Transactional
    public View update(ID id, Update request) {
        String key = cacheKey(id);
        View result = super.update(id, request);
        cache.evict(region, key);
        return result;
    }

    @Override
    @Transactional
    public void delete(ID id) {
        String key = cacheKey(id);
        super.delete(id);
        cache.evict(region, key);
    }
}
