package com.phat.common.core.error;

public enum CommonErrorCode implements ErrorCode {
    INVALID_INPUT("COMMON_001", "Invalid input"),
    INTERNAL_SERVER_ERROR("COMMON_002", "Internal server error"),
    NOT_FOUND("COMMON_003", "Resource not found"),
    VERSION_CONFLICT("COMMON_004", "Resource was modified. Reload it before retrying.");

    private final String errorCode;
    private final String errorDescription;

    CommonErrorCode(String errorCode, String errorDescription) {
        this.errorCode = errorCode;
        this.errorDescription = errorDescription;
    }

    @Override
    public String getErrorCode() {
        return errorCode;
    }

    @Override
    public String getErrorDescription() {
        return errorDescription;
    }
}
