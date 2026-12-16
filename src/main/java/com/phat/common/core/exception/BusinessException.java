package com.phat.common.core.exception;

import com.phat.common.core.error.ErrorCode;

public class BusinessException extends GlobalException {
    public BusinessException(ErrorCode error) {
        super(error);
    }

    public BusinessException(ErrorCode error, Throwable cause) {
        super(error, cause);
    }

    public BusinessException(ErrorCode error, String message) {
        super(error, message, null);
    }

    public BusinessException(ErrorCode error, String message, Throwable cause) {
        super(error, message, cause);
    }
}
