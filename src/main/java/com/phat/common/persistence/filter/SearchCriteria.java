package com.phat.common.persistence.filter;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

public final class SearchCriteria {
    private final String field;
    private final SearchOperator operator;
    private final Object value;

    @JsonCreator
    public SearchCriteria(
        @JsonProperty("field") String field,
        @JsonProperty("operator") SearchOperator operator,
        @JsonProperty("value") Object value) {
        this.field = field;
        this.operator = operator;
        this.value = value;
    }

    public String getField() {
        return field;
    }

    public String field() {
        return field;
    }

    public SearchOperator getOperator() {
        return operator;
    }

    public SearchOperator operator() {
        return operator;
    }

    public Object getValue() {
        return value;
    }

    public Object value() {
        return value;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof SearchCriteria other
                && Objects.equals(field, other.field)
                && Objects.equals(operator, other.operator)
                && Objects.equals(value, other.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(field, operator, value);
    }

    @Override
    public String toString() {
        return "SearchCriteria[field=" + field
                + ", operator=" + operator
                + ", value=" + value
                + "]";
    }
}
