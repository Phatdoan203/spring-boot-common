package com.phat.common.core;

import com.phat.common.core.error.CommonErrorCode;
import com.phat.common.core.error.ErrorCode;
import com.phat.common.core.exception.BusinessException;
import com.phat.common.core.exception.GlobalException;
import com.phat.common.core.exception.SystemException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionTest {
    private enum CustomError implements ErrorCode {
        NOT_FOUND;

        public String getErrorCode() { return "CUSTOM_001"; }
        public String getErrorDescription() { return "Item not found"; }
    }

    private static class ItemNotFoundException extends BusinessException {
        ItemNotFoundException() {
            super(CustomError.NOT_FOUND);
        }
    }

    @Test
    void customExceptionUsesConsumerEnum() {
        GlobalException error = new ItemNotFoundException();
        assertEquals("CUSTOM_001", error.getErrorCode());
        assertEquals("Item not found", error.getErrorDescription());
        assertEquals(error.getErrorDescription(), error.getMessage());
        assertNull(error.getCause());
    }

    @Test
    void customMessageKeepsOriginalDescription() {
        var error = new BusinessException(CommonErrorCode.INVALID_INPUT, "Missing name");
        assertEquals("COMMON_001", error.getErrorCode());
        assertEquals("Invalid input", error.getErrorDescription());
        assertEquals("Missing name", error.getMessage());
    }

    @Test
    void systemErrorPreservesCauseWithoutCopyingItsMessage() {
        var cause = new IllegalStateException("internal details");
        GlobalException error = new SystemException(CommonErrorCode.INTERNAL_SERVER_ERROR, cause);
        assertSame(cause, error.getCause());
        assertEquals("COMMON_002", error.getErrorCode());
        assertEquals("Internal server error", error.getMessage());
    }

    @Test
    void rejectsMissingError() {
        assertThrows(NullPointerException.class, () -> new BusinessException(null));
    }
}
