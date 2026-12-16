package com.phat.common.core.exception;

import com.phat.common.core.error.CommonErrorCode;

public class MissingVersionException extends BusinessException {
    public MissingVersionException() {
        super(CommonErrorCode.INVALID_INPUT, "Version is required to update this resource");
    }
}
