package com.phat.common.core.exception;

import com.phat.common.core.error.ErrorCode;

import java.util.Objects;

public abstract class GlobalException extends RuntimeException {
    private final String errorCode;
    private final String errorDescription;

    protected GlobalException(ErrorCode error) {
        this(error, null, null);
    }

    protected GlobalException(ErrorCode error, Throwable cause) {
        this(error, null, cause);
    }

    protected GlobalException(ErrorCode error, String message, Throwable cause) {
        super(Objects.requireNonNullElse(message, error.getErrorDescription()), cause);
        this.errorCode = error.getErrorCode();
        this.errorDescription = error.getErrorDescription();
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorDescription() {
        return errorDescription;
    }
}
