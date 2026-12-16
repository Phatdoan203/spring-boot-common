package com.phat.common.core.exception;

import com.phat.common.core.error.ErrorCode;

public class SystemException extends GlobalException {
    public SystemException(ErrorCode error) {
        super(error);
    }

    public SystemException(ErrorCode error, Throwable cause) {
        super(error, cause);
    }

    public SystemException(ErrorCode error, String message) {
        super(error, message, null);
    }

    public SystemException(ErrorCode error, String message, Throwable cause) {
        super(error, message, cause);
    }
}
