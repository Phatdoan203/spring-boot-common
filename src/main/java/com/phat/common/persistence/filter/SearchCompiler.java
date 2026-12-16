package com.phat.common.persistence.filter;

import com.phat.common.persistence.pagination.PageLimits;
import org.springframework.core.convert.support.DefaultConversionService;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SearchCompiler {
    private static final int MAX_DEPTH = 8;
    private static final int MAX_NODES = 100;
    private static final int MAX_LIST_SIZE = 100;

    private SearchCompiler() {}

    public static SearchRequest compile(SearchRequest request, Map<String, SearchField> fields, String uniquePath) {
        PageLimits.offset(request.page(), request.size());
        var filter = request.filter() == null ? null : group(request.filter(), fields, 1, new int[]{0});
        var sort = new ArrayList<SortCriteria>();
        var paths = new HashSet<String>();
        for (var item : orEmpty(request.sort())) {
            if (sort.size() >= 10 || item == null || item.direction() == null) {
                throw new InvalidSearchException("Invalid sort");
            }
            var field = field(fields, item.field());
            if (!field.sortable() || !paths.add(field.path())) throw new InvalidSearchException("Invalid sort field");
            sort.add(new SortCriteria(field.path(), item.direction()));
        }
        if (!paths.contains(uniquePath)) sort.add(new SortCriteria(uniquePath, SortCriteria.Direction.ASC));
        return new SearchRequest(filter, List.copyOf(sort), request.page(), request.size());
    }

    private static FilterGroup group(FilterGroup input, Map<String, SearchField> fields, int depth, int[] nodes) {
        if (input == null || input.operator() == null || depth > MAX_DEPTH || ++nodes[0] > MAX_NODES) {
            throw new InvalidSearchException("Invalid or oversized filter group");
        }
        var filters = new ArrayList<SearchCriteria>();
        var groups = new ArrayList<FilterGroup>();
        for (var criterion : orEmpty(input.filters())) {
            if (criterion == null || criterion.operator() == null || ++nodes[0] > MAX_NODES) {
                throw new InvalidSearchException("Invalid or oversized filter");
            }
            var field = field(fields, criterion.field());
            var operator = criterion.operator();
            if (!field.operators().contains(operator)) throw new InvalidSearchException("Operator is not allowed");
            filters.add(new SearchCriteria(field.path(), operator, value(criterion.value(), operator, field.type())));
        }
        for (var child : orEmpty(input.groups())) groups.add(group(child, fields, depth + 1, nodes));
        if (filters.isEmpty() && groups.isEmpty()) throw new InvalidSearchException("Filter group must not be empty");
        return new FilterGroup(input.operator(), List.copyOf(filters), List.copyOf(groups));
    }

    private static SearchField field(Map<String, SearchField> fields, String alias) {
        var field = alias == null ? null : fields.get(alias);
        if (field == null) throw new InvalidSearchException("Unknown search field");
        return field;
    }

    private static Object value(Object raw, SearchOperator operator, Class<?> type) {
        return switch (operator) {
            case IS_NULL, IS_NOT_NULL -> {
                if (raw != null) throw new InvalidSearchException("Null checks do not accept a value");
                yield null;
            }
            case IN, NOT_IN, BETWEEN -> {
                if (!(raw instanceof List<?> list) || list.isEmpty() || list.size() > MAX_LIST_SIZE
                        || (operator == SearchOperator.BETWEEN && list.size() != 2)) {
                    throw new InvalidSearchException("Invalid list of filter values");
                }
                var values = list.stream().map(item -> scalar(item, type)).toList();
                if (operator == SearchOperator.BETWEEN) values.forEach(SearchCompiler::requireComparable);
                yield values;
            }
            case LIKE -> {
                if (type != String.class || !(raw instanceof String pattern) || pattern.isEmpty()) {
                    throw new InvalidSearchException("LIKE requires non-empty text");
                }
                yield "%" + pattern.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            }
            case GT, GTE, LT, LTE -> requireComparable(scalar(raw, type));
            case EQ, NE -> scalar(raw, type);
        };
    }

    private static Comparable<?> requireComparable(Object value) {
        if (value instanceof Comparable<?> comparable) return comparable;
        throw new InvalidSearchException("Filter value must be comparable");
    }

    private static Object scalar(Object raw, Class<?> type) {
        if (!(raw instanceof String || raw instanceof Number || raw instanceof Boolean
                || raw instanceof UUID || raw instanceof Enum<?> || raw instanceof java.time.temporal.TemporalAccessor)) {
            throw new InvalidSearchException("Expected a scalar filter value");
        }
        if (!type.isPrimitive() && type.isInstance(raw)) return raw;
        try {
            // Converting through text rejects fractional or overflowing values for integral fields.
            String text = raw.toString();
            Object result;
            if (type == java.time.Instant.class) result = java.time.Instant.parse(text);
            else if (type == java.time.LocalDate.class) result = java.time.LocalDate.parse(text);
            else if (type == java.time.LocalDateTime.class) result = java.time.LocalDateTime.parse(text);
            else if (type == java.time.OffsetDateTime.class) result = java.time.OffsetDateTime.parse(text);
            else result = DefaultConversionService.getSharedInstance().convert(text, type);
            if (result != null) return result;
        } catch (IllegalArgumentException | org.springframework.core.convert.ConversionException
                 | java.time.DateTimeException ignored) {
            // Keep malformed values out of the error response.
        }
        throw new InvalidSearchException("Filter value has an incompatible type");
    }

    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
