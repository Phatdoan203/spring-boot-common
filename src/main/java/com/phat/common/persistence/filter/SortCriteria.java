package com.phat.common.persistence.filter;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

public final class SortCriteria {
    private final String field;
    private final Direction direction;

    @JsonCreator
    public SortCriteria(
        @JsonProperty("field") String field,
        @JsonProperty("direction") Direction direction) {
        this.field = field;
        this.direction = direction;
    }

    public String getField() {
        return field;
    }

    public String field() {
        return field;
    }

    public Direction getDirection() {
        return direction;
    }

    public Direction direction() {
        return direction;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof SortCriteria other
                && Objects.equals(field, other.field)
                && Objects.equals(direction, other.direction);
    }

    @Override
    public int hashCode() {
        return Objects.hash(field, direction);
    }

    @Override
    public String toString() {
        return "SortCriteria[field=" + field
                + ", direction=" + direction
                + "]";
    }

    public enum Direction { ASC, DESC }
}
