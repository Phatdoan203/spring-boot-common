package com.phat.common.core.exception;

import com.phat.common.core.error.CommonErrorCode;

public class OptimisticConflictException extends BusinessException {
    public OptimisticConflictException() {
        this(null);
    }

    public OptimisticConflictException(Throwable cause) {
        super(CommonErrorCode.VERSION_CONFLICT, cause);
    }
}
