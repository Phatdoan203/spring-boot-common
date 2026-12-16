package com.phat.common.core.exception;

import com.phat.common.core.error.CommonErrorCode;

public class ResourceNotFoundException extends BusinessException {
    public ResourceNotFoundException() {
        super(CommonErrorCode.NOT_FOUND);
    }
}
