package com.phat.common.persistence.filter;

import java.util.Objects;
import java.util.Set;

/** Consumer-owned mapping. The path is a JPA attribute or a qualified JDBC column. */
public final class SearchField {
    private final String path;
    private final Class<?> type;
    private final Set<SearchOperator> operators;
    private final boolean sortable;

    public SearchField(String path, Class<?> type, Set<SearchOperator> operators, boolean sortable) {
        if (path == null || !path.matches("[a-zA-Z_][a-zA-Z_0-9]*(\\.[a-zA-Z_][a-zA-Z_0-9]*)?")) {
            throw new IllegalArgumentException("Invalid search field mapping");
        }
        Objects.requireNonNull(type);
        operators = Set.copyOf(operators);
        this.path = path;
        this.type = type;
        this.operators = operators;
        this.sortable = sortable;
    }

    public String getPath() {
        return path;
    }

    public String path() {
        return path;
    }

    public Class<?> getType() {
        return type;
    }

    public Class<?> type() {
        return type;
    }

    public Set<SearchOperator> getOperators() {
        return operators;
    }

    public Set<SearchOperator> operators() {
        return operators;
    }

    public boolean isSortable() {
        return sortable;
    }

    public boolean sortable() {
        return sortable;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof SearchField other
                && Objects.equals(path, other.path)
                && Objects.equals(type, other.type)
                && Objects.equals(operators, other.operators)
                && sortable == other.sortable;
    }

    @Override
    public int hashCode() {
        return Objects.hash(path, type, operators, sortable);
    }

    @Override
    public String toString() {
        return "SearchField[path=" + path
                + ", type=" + type
                + ", operators=" + operators
                + ", sortable=" + sortable
                + "]";
    }
}
