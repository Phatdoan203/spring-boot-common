package com.phat.common.persistence.filter;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

import java.util.List;

public final class SearchRequest {
    private final FilterGroup filter;
    private final List<SortCriteria> sort;
    private final int page;
    private final int size;

    @JsonCreator
    public SearchRequest(
        @JsonProperty("filter") FilterGroup filter,
        @JsonProperty("sort") List<SortCriteria> sort,
        @JsonProperty("page") int page,
        @JsonProperty("size") int size) {
        this.filter = filter;
        this.sort = sort;
        this.page = page;
        this.size = size;
    }

    public FilterGroup getFilter() {
        return filter;
    }

    public FilterGroup filter() {
        return filter;
    }

    public List<SortCriteria> getSort() {
        return sort;
    }

    public List<SortCriteria> sort() {
        return sort;
    }

    public int getPage() {
        return page;
    }

    public int page() {
        return page;
    }

    public int getSize() {
        return size;
    }

    public int size() {
        return size;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof SearchRequest other
                && Objects.equals(filter, other.filter)
                && Objects.equals(sort, other.sort)
                && page == other.page
                && size == other.size;
    }

    @Override
    public int hashCode() {
        return Objects.hash(filter, sort, page, size);
    }

    @Override
    public String toString() {
        return "SearchRequest[filter=" + filter
                + ", sort=" + sort
                + ", page=" + page
                + ", size=" + size
                + "]";
    }
}
