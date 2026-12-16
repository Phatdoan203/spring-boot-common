package com.phat.common.validation;

/** Public validation detail. Rejected values are deliberately excluded. */
public final class FieldViolation {
    private final String field;
    private final String code;
    private final String message;

    public FieldViolation(String field, String code, String message) {
        this.field = field;
        this.code = code;
        this.message = message;
    }

    public String getField() { return field; }
    public String getCode() { return code; }
    public String getMessage() { return message; }
}
