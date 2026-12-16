package com.phat.common.persistence.jdbc;

import java.util.Objects;

import com.phat.common.persistence.filter.*;
import com.phat.common.persistence.pagination.PageLimits;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class DynamicSqlBuilder {
    private DynamicSqlBuilder() {}

    public static final class Search {
        private final String predicate;
        private final String orderBy;
        private final Map<String, Object> filterParameters;
        private final Map<String, Object> pageParameters;

        public Search(
            String predicate,
            String orderBy,
            Map<String, Object> filterParameters,
            Map<String, Object> pageParameters) {
            this.predicate = predicate;
            this.orderBy = orderBy;
            this.filterParameters = filterParameters;
            this.pageParameters = pageParameters;
        }

        public String getPredicate() {
            return predicate;
        }

        public String predicate() {
            return predicate;
        }

        public String getOrderBy() {
            return orderBy;
        }

        public String orderBy() {
            return orderBy;
        }

        public Map<String, Object> getFilterParameters() {
            return filterParameters;
        }

        public Map<String, Object> filterParameters() {
            return filterParameters;
        }

        public Map<String, Object> getPageParameters() {
            return pageParameters;
        }

        public Map<String, Object> pageParameters() {
            return pageParameters;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof Search other
                    && Objects.equals(predicate, other.predicate)
                    && Objects.equals(orderBy, other.orderBy)
                    && Objects.equals(filterParameters, other.filterParameters)
                    && Objects.equals(pageParameters, other.pageParameters);
        }

        @Override
        public int hashCode() {
            return Objects.hash(predicate, orderBy, filterParameters, pageParameters);
        }

        @Override
        public String toString() {
            return "Search[predicate=" + predicate
                    + ", orderBy=" + orderBy
                    + ", filterParameters=" + filterParameters
                    + ", pageParameters=" + pageParameters
                    + "]";
        }
    }

    /** The unique column must be a trusted consumer-owned identifier. */
    public static Search build(SearchRequest input, Map<String, SearchField> fields, String uniqueColumn) {
        if (uniqueColumn == null || !uniqueColumn.matches("[a-zA-Z_][a-zA-Z_0-9]*(\\.[a-zA-Z_][a-zA-Z_0-9]*)?")) {
            throw new IllegalArgumentException("Invalid unique column");
        }
        var request = SearchCompiler.compile(input, fields, uniqueColumn);
        var params = new LinkedHashMap<String, Object>();
        String predicate = request.filter() == null ? "1 = 1" : predicate(request.filter(), params);
        String order = request.sort().stream().map(item -> item.field() + " " + item.direction())
                .collect(Collectors.joining(", "));
        var page = new LinkedHashMap<>(params);
        page.put("commonLimit", request.size());
        page.put("commonOffset", PageLimits.offset(request.page(), request.size()));
        return new Search(predicate, order, Map.copyOf(params), Map.copyOf(page));
    }

    private static String predicate(FilterGroup group, Map<String, Object> params) {
        var values = new ArrayList<String>();
        for (var filter : group.filters()) values.add(predicate(filter, params));
        for (var child : group.groups()) values.add(predicate(child, params));
        return "(" + String.join(" " + group.operator() + " ", values) + ")";
    }

    private static String predicate(SearchCriteria filter, Map<String, Object> params) {
        String column = filter.field();
        Object value = filter.value();
        return switch (filter.operator()) {
            case EQ -> column + " = " + bind(params, value);
            case NE -> column + " <> " + bind(params, value);
            case GT -> column + " > " + bind(params, value);
            case GTE -> column + " >= " + bind(params, value);
            case LT -> column + " < " + bind(params, value);
            case LTE -> column + " <= " + bind(params, value);
            case LIKE -> column + " LIKE " + bind(params, value) + " ESCAPE '!'";
            case IN -> column + " IN (" + bind(params, value) + ")";
            case NOT_IN -> column + " NOT IN (" + bind(params, value) + ")";
            case BETWEEN -> {
                var bounds = (List<?>) value;
                yield column + " BETWEEN " + bind(params, bounds.get(0)) + " AND " + bind(params, bounds.get(1));
            }
            case IS_NULL -> column + " IS NULL";
            case IS_NOT_NULL -> column + " IS NOT NULL";
        };
    }

    private static String bind(Map<String, Object> params, Object value) {
        String name = "commonFilter" + params.size();
        params.put(name, jdbcValue(value));
        return ":" + name;
    }

    private static Object jdbcValue(Object value) {
        return switch (value) {
            case Enum<?> item -> item.name();
            case Instant instant -> Timestamp.from(instant);
            case List<?> list -> list.stream().map(DynamicSqlBuilder::jdbcValue).toList();
            default -> value;
        };
    }
}
