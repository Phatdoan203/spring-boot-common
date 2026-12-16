package com.phat.common.persistence.filter;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

import java.util.List;

public final class FilterGroup {
    private final LogicalOperator operator;
    private final List<SearchCriteria> filters;
    private final List<FilterGroup> groups;

    @JsonCreator
    public FilterGroup(
        @JsonProperty("operator") LogicalOperator operator,
        @JsonProperty("filters") List<SearchCriteria> filters,
        @JsonProperty("groups") List<FilterGroup> groups) {
        this.operator = operator;
        this.filters = filters;
        this.groups = groups;
    }

    public LogicalOperator getOperator() {
        return operator;
    }

    public LogicalOperator operator() {
        return operator;
    }

    public List<SearchCriteria> getFilters() {
        return filters;
    }

    public List<SearchCriteria> filters() {
        return filters;
    }

    public List<FilterGroup> getGroups() {
        return groups;
    }

    public List<FilterGroup> groups() {
        return groups;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof FilterGroup other
                && Objects.equals(operator, other.operator)
                && Objects.equals(filters, other.filters)
                && Objects.equals(groups, other.groups);
    }

    @Override
    public int hashCode() {
        return Objects.hash(operator, filters, groups);
    }

    @Override
    public String toString() {
        return "FilterGroup[operator=" + operator
                + ", filters=" + filters
                + ", groups=" + groups
                + "]";
    }
}
