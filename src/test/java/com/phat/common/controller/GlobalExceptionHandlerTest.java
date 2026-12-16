package com.phat.common.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.phat.common.core.error.CommonErrorCode;
import com.phat.common.core.exception.BusinessException;
import com.phat.common.context.RequestContext;
import com.phat.common.context.RequestContextHolder;
import com.phat.common.core.exception.MissingVersionException;
import com.phat.common.core.exception.OptimisticConflictException;
import com.phat.common.core.exception.ResourceNotFoundException;
import com.phat.common.persistence.pagination.InvalidPageException;
import com.phat.common.persistence.filter.InvalidSearchException;
import com.phat.common.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.slf4j.MDC;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpMethod;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.FORBIDDEN;

class GlobalExceptionHandlerTest {
    public void submit(Object payload) {}

    @ResponseStatus(FORBIDDEN)
    static class Denied extends RuntimeException {}

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final WebRequest request = mock(WebRequest.class, withSettings().mockMaker(MockMakers.PROXY));
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void returnsEveryFieldWithoutRejectedValuesOrInterpolatedMessages() throws Exception {
        var binding = new BeanPropertyBindingResult(new Object(), "body");
        binding.addError(new FieldError("body", "email", "secret-email", false,
                new String[]{"Email"}, null, "contains secret-email"));
        binding.addError(new FieldError("body", "name", "", false, new String[]{"NotBlank"}, null, "required"));
        var parameter = new MethodParameter(getClass().getMethod("submit", Object.class), 0);
        try (var ignored = MDC.putCloseable("traceId", "trace-04")) {
            var response = handler.handleException(new MethodArgumentNotValidException(parameter, binding), request);
            assertEquals(400, response.getStatusCode().value());
            var tree = json.valueToTree(response.getBody());
            assertEquals("trace-04", tree.get("traceId").asText());
            assertEquals(2, tree.get("data").size());
            assertEquals("email", tree.at("/data/0/field").asText());
            assertEquals("NotBlank", tree.at("/data/1/code").asText());
            assertFalse(tree.toString().contains("secret-email"));
        }
    }

    @Test
    void malformedBodyUsesSafeMessageAndFrameworkHeadersArePreserved() throws Exception {
        var malformed = handler.handleException(new HttpMessageNotReadableException("internal JSON parser details",
                mock(org.springframework.http.HttpInputMessage.class, withSettings().mockMaker(MockMakers.PROXY))), request);
        assertEquals(400, malformed.getStatusCode().value());
        assertFalse(json.writeValueAsString(malformed.getBody()).contains("internal JSON parser details"));
        var method = handler.handleException(new HttpRequestMethodNotSupportedException("POST", List.of("GET")), request);
        assertEquals(405, method.getStatusCode().value());
        assertTrue(method.getHeaders().getAllow().contains(HttpMethod.GET));
    }

    @Test
    void mapsCrudErrorsWithTraceFromRequestContext() {
        try (var ignored = RequestContextHolder.open(new RequestContext("ctx-trace", null))) {
            var missing = handler.business(new ResourceNotFoundException(), request);
            assertEquals(404, missing.getStatusCode().value());
            assertEquals("COMMON_003", ((ApiResponse<?>) missing.getBody()).getErrorCode());
            assertEquals("ctx-trace", ((ApiResponse<?>) missing.getBody()).getTraceId());
            var page = handler.invalidInput(new InvalidPageException(), request);
            assertEquals(400, page.getStatusCode().value());
            var version = handler.business(new MissingVersionException(), request);
            assertEquals(400, version.getStatusCode().value());
            assertEquals("Version is required to update this resource",
                    ((ApiResponse<?>) version.getBody()).getMessage());
        }
    }

    @Test
    void mapsDomainAndUnexpectedErrors() {
        var search = handler.invalidInput(new InvalidSearchException("Unknown search field"), request);
        assertEquals(400, search.getStatusCode().value());
        var conflict = handler.business(new OptimisticConflictException(), request);
        assertEquals(409, conflict.getStatusCode().value());
        assertEquals("COMMON_004", ((ApiResponse<?>) conflict.getBody()).getErrorCode());
        var custom = new BusinessException(CommonErrorCode.INVALID_INPUT, "private payload");
        assertEquals("Invalid input", ((ApiResponse<?>) handler.business(custom, request).getBody()).getMessage());
        var failure = handler.unexpected(new IllegalStateException("private server details"), request);
        assertEquals(500, failure.getStatusCode().value());
        assertEquals("Internal server error", ((ApiResponse<?>) failure.getBody()).getMessage());
        assertEquals(403, handler.unexpected(new Denied(), request).getStatusCode().value());
        var resolver = new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);
        assertEquals("handleException", resolver.resolveMethodByExceptionType(MethodArgumentNotValidException.class).getName());
        assertEquals("business", resolver.resolveMethodByExceptionType(OptimisticConflictException.class).getName());
    }
}
