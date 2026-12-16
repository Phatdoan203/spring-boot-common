package com.phat.common.persistence.specification;

import java.util.Objects;

import com.phat.common.persistence.filter.*;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class SpecificationBuilder {
    private SpecificationBuilder() {}

    public static final class Search<T> {
        private final Specification<T> specification;
        private final Pageable pageable;

        public Search(Specification<T> specification, Pageable pageable) {
            this.specification = specification;
            this.pageable = pageable;
        }

        public Specification<T> getSpecification() {
            return specification;
        }

        public Specification<T> specification() {
            return specification;
        }

        public Pageable getPageable() {
            return pageable;
        }

        public Pageable pageable() {
            return pageable;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof Search<?> other
                    && Objects.equals(specification, other.specification)
                    && Objects.equals(pageable, other.pageable);
        }

        @Override
        public int hashCode() {
            return Objects.hash(specification, pageable);
        }

        @Override
        public String toString() {
            return "Search[specification=" + specification
                    + ", pageable=" + pageable
                    + "]";
        }
    }

    public static <T> Search<T> build(SearchRequest input, Map<String, SearchField> fields, String idAttribute) {
        var request = SearchCompiler.compile(input, fields, idAttribute);
        var sort = request.sort().stream().map(item -> new Sort.Order(
                Sort.Direction.valueOf(item.direction().name()), attribute(item.field()))).toList();
        Specification<T> spec = request.filter() == null
                ? (root, query, cb) -> null
                : (root, query, cb) -> predicate(request.filter(), root, cb);
        validateAttributes(request.filter());
        return new Search<>(spec, PageRequest.of(request.page(), request.size(), Sort.by(sort)));
    }

    private static void validateAttributes(FilterGroup group) {
        if (group == null) return;
        group.filters().forEach(filter -> attribute(filter.field()));
        group.groups().forEach(SpecificationBuilder::validateAttributes);
    }

    private static String attribute(String path) {
        if (path == null || !path.matches("[a-zA-Z_][a-zA-Z_0-9]*")) {
            throw new IllegalArgumentException("JPA search requires a direct attribute");
        }
        return path;
    }

    private static Predicate predicate(FilterGroup group, Root<?> root, CriteriaBuilder cb) {
        List<Predicate> predicates = new ArrayList<>();
        for (var filter : group.filters()) predicates.add(predicate(root.get(filter.field()), cb, filter));
        for (var child : group.groups()) predicates.add(predicate(child, root, cb));
        var array = predicates.toArray(Predicate[]::new);
        return group.operator() == LogicalOperator.AND ? cb.and(array) : cb.or(array);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Predicate predicate(Path path, CriteriaBuilder cb, SearchCriteria filter) {
        Object value = filter.value();
        return switch (filter.operator()) {
            case EQ -> cb.equal(path, value);
            case NE -> cb.notEqual(path, value);
            case GT -> cb.greaterThan(path, (Comparable) value);
            case GTE -> cb.greaterThanOrEqualTo(path, (Comparable) value);
            case LT -> cb.lessThan(path, (Comparable) value);
            case LTE -> cb.lessThanOrEqualTo(path, (Comparable) value);
            case LIKE -> cb.like(path, (String) value, '!');
            case IN -> path.in((List<?>) value);
            case NOT_IN -> cb.not(path.in((List<?>) value));
            case BETWEEN -> {
                var bounds = (List<?>) value;
                yield cb.between(path, (Comparable) bounds.get(0), (Comparable) bounds.get(1));
            }
            case IS_NULL -> cb.isNull(path);
            case IS_NOT_NULL -> cb.isNotNull(path);
        };
    }
}
