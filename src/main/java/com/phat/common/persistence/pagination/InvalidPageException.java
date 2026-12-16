package com.phat.common.persistence.pagination;

public class InvalidPageException extends IllegalArgumentException {
    public InvalidPageException() {
        super("Expected page >= 0, size between 1 and 100 and offset within integer range");
    }
}
