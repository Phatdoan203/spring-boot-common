package com.phat.common.response;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

import java.util.List;
import java.util.function.Function;

public final class PageResponse<T> {
    private final List<T> content;
    private final int page;
    private final int size;
    private final long totalElements;

    @JsonCreator
    public PageResponse(
        @JsonProperty("content") List<T> content,
        @JsonProperty("page") int page,
        @JsonProperty("size") int size,
        @JsonProperty("totalElements") long totalElements) {
        content = List.copyOf(content);
        this.content = content;
        this.page = page;
        this.size = size;
        this.totalElements = totalElements;
    }

    public List<T> getContent() {
        return content;
    }

    public List<T> content() {
        return content;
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

    public long getTotalElements() {
        return totalElements;
    }

    public long totalElements() {
        return totalElements;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof PageResponse<?> other
                && Objects.equals(content, other.content)
                && page == other.page
                && size == other.size
                && totalElements == other.totalElements;
    }

    @Override
    public int hashCode() {
        return Objects.hash(content, page, size, totalElements);
    }

    @Override
    public String toString() {
        return "PageResponse[content=" + content
                + ", page=" + page
                + ", size=" + size
                + ", totalElements=" + totalElements
                + "]";
    }

    public <R> PageResponse<R> map(Function<T, R> mapper) {
        return new PageResponse<>(content.stream().map(mapper).toList(), page, size, totalElements);
    }
}
