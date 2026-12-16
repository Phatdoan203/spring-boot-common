package com.phat.common.persistence.jpa;

import com.phat.common.persistence.BaseRepository;
import com.phat.common.core.exception.MissingVersionException;
import com.phat.common.core.exception.OptimisticConflictException;
import com.phat.common.persistence.filter.SearchField;
import com.phat.common.persistence.filter.SearchRequest;
import com.phat.common.persistence.pagination.PageLimits;
import com.phat.common.persistence.specification.SpecificationBuilder;
import com.phat.common.response.PageResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.metamodel.SingularAttribute;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.Map;

/** Extend in a concrete @Repository. Requires a single sortable identifier attribute. */
public abstract class BaseJpaRepository<T, ID> extends SimpleJpaRepository<T, ID>
        implements BaseRepository<T, ID> {
    private final EntityManager em;
    private final Sort order;
    private final Member versionMember;

    protected BaseJpaRepository(Class<T> type, EntityManager em) {
        super(type, em);
        this.em = em;
        var model = em.getMetamodel().entity(type);
        if (!model.hasSingleIdAttribute() || model.getIdType().getPersistenceType()
                != jakarta.persistence.metamodel.Type.PersistenceType.BASIC) {
            throw new IllegalArgumentException("Default pagination requires a basic single-column ID");
        }
        order = Sort.by(model.getId(model.getIdType().getJavaType()).getName());
        versionMember = model.getSingularAttributes().stream()
                .filter(SingularAttribute::isVersion)
                .findFirst().map(SingularAttribute::getJavaMember).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<T> findPage(int page, int size) {
        PageLimits.offset(page, size);
        var result = findAll(PageRequest.of(page, size, order));
        return new PageResponse<>(result.getContent(), page, size, result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public PageResponse<T> search(SearchRequest request, Map<String, SearchField> fields,
                                  Specification<T> consumerConditions) {
        SpecificationBuilder.Search<T> search = SpecificationBuilder.build(
                request, fields, order.iterator().next().getProperty());
        var spec = consumerConditions == null ? search.specification() : search.specification().and(consumerConditions);
        var result = findAll(spec, search.pageable());
        return new PageResponse<>(result.getContent(), request.page(), request.size(), result.getTotalElements());
    }

    @Override
    @Transactional
    public T insert(T entity) {
        em.persist(entity);
        em.flush();
        return entity;
    }

    @Override
    public void checkUpdateVersion(T current, Object expectedVersion) {
        if (versionMember == null) return;
        if (expectedVersion == null) throw new MissingVersionException();
        Object currentVersion = switch (versionMember) {
            case Field field -> {
                ReflectionUtils.makeAccessible(field);
                yield ReflectionUtils.getField(field, current);
            }
            case Method getter -> {
                ReflectionUtils.makeAccessible(getter);
                yield ReflectionUtils.invokeMethod(getter, current);
            }
            default -> throw new IllegalStateException("Unsupported JPA version member");
        };
        if (!sameVersion(currentVersion, expectedVersion)) throw new OptimisticConflictException();
    }

    /** JSON may bind the client's version as Integer while the entity uses Long, so compare numbers by value. */
    private static boolean sameVersion(Object current, Object expected) {
        if (current instanceof Number a && expected instanceof Number b) {
            try {
                return new BigDecimal(a.toString()).compareTo(new BigDecimal(b.toString())) == 0;
            } catch (NumberFormatException notFinite) {
                return false;
            }
        }
        return Objects.equals(current, expected);
    }

    @Override
    @Transactional
    public T update(ID id, T entity) {
        if (!em.contains(entity) || !Objects.equals(id,
                em.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(entity))) {
            throw new IllegalArgumentException("Update the managed entity without changing its ID");
        }
        try {
            em.flush();
        } catch (OptimisticLockException | OptimisticLockingFailureException conflict) {
            throw new OptimisticConflictException(conflict);
        }
        return entity;
    }

    @Override
    @Transactional
    public boolean remove(ID id) {
        var entity = findById(id);
        entity.ifPresent(em::remove);
        return entity.isPresent();
    }
}
