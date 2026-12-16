package com.phat.common.controller;

import com.phat.common.core.error.CommonErrorCode;
import com.phat.common.core.exception.BusinessException;
import com.phat.common.core.exception.MissingVersionException;
import com.phat.common.core.exception.OptimisticConflictException;
import com.phat.common.core.exception.ResourceNotFoundException;
import com.phat.common.persistence.filter.InvalidSearchException;
import com.phat.common.persistence.pagination.InvalidPageException;
import com.phat.common.response.ApiResponse;
import com.phat.common.validation.FieldViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.phat.common.context.TraceIds;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.ArrayList;
import java.util.List;

@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final BusinessErrorHttpStatusResolver businessStatuses;

    public GlobalExceptionHandler() {
        this(failure -> null);
    }

    public GlobalExceptionHandler(BusinessErrorHttpStatusResolver businessStatuses) {
        this.businessStatuses = java.util.Objects.requireNonNull(businessStatuses);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Object> business(BusinessException failure, WebRequest request) {
        HttpStatusCode status = switch (failure) {
            case ResourceNotFoundException ignored -> HttpStatus.NOT_FOUND;
            case OptimisticConflictException ignored -> HttpStatus.CONFLICT;
            case MissingVersionException ignored -> HttpStatus.BAD_REQUEST;
            default -> resolveBusinessStatus(failure);
        };
        String message = failure instanceof MissingVersionException
                ? failure.getMessage() : failure.getErrorDescription();
        return respond(failure, new ApiResponse<>(null, failure.getErrorCode(), message, TraceIds.current()),
                HttpHeaders.EMPTY, status, request);
    }

    private HttpStatusCode resolveBusinessStatus(BusinessException failure) {
        HttpStatusCode status = businessStatuses.resolve(failure);
        return status != null && status.is4xxClientError() ? status : HttpStatus.BAD_REQUEST;
    }

    @ExceptionHandler({InvalidPageException.class, InvalidSearchException.class})
    public ResponseEntity<Object> invalidInput(Exception failure, WebRequest request) {
        return respond(failure, invalid(failure.getMessage(), null), HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> constraintViolation(ConstraintViolationException failure, WebRequest request) {
        var errors = new ArrayList<FieldViolation>();
        for (var violation : failure.getConstraintViolations()) {
            String field = null;
            for (var node : violation.getPropertyPath()) {
                if (node.getKind() == ElementKind.RETURN_VALUE) return unexpected(failure, request);
                if (node.getKind() == ElementKind.PARAMETER || node.getKind() == ElementKind.PROPERTY) {
                    field = node.getName();
                }
            }
            errors.add(violation(field == null ? "$" : field,
                    violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName()));
        }
        return respond(failure, invalid("Validation failed", errors), HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> unexpected(Exception failure, WebRequest request) {
        var annotated = AnnotatedElementUtils.findMergedAnnotation(failure.getClass(), ResponseStatus.class);
        var status = annotated == null ? HttpStatus.INTERNAL_SERVER_ERROR : annotated.code();
        return handleExceptionInternal(failure, null, HttpHeaders.EMPTY, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception failure, Object body, HttpHeaders headers,
                                                              HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("Request failed (traceId={})", TraceIds.current(), failure);
            return respond(failure, ApiResponse.error(CommonErrorCode.INTERNAL_SERVER_ERROR), headers, status, request);
        }
        if (failure instanceof MethodArgumentNotValidException validation) {
            return respond(failure, invalid("Validation failed", validation.getBindingResult().getAllErrors()
                    .stream().map(error -> violation("$", error)).toList()), headers, status, request);
        }
        if (failure instanceof HandlerMethodValidationException validation) {
            var errors = new ArrayList<FieldViolation>();
            for (var result : validation.getParameterValidationResults()) {
                var parameter = result.getMethodParameter();
                String name = parameter.getParameterName();
                for (var error : result.getResolvableErrors()) {
                    String fallback = name == null ? "arg" + parameter.getParameterIndex() : name;
                    errors.add(error instanceof ObjectError field ? violation(fallback, field)
                            : violation(fallback, constraintCode(error)));
                }
            }
            for (var error : validation.getCrossParameterValidationResults()) {
                errors.add(violation("$", constraintCode(error)));
            }
            return respond(failure, invalid("Validation failed", errors), headers, status, request);
        }
        if (failure instanceof HttpMessageNotReadableException) {
            return respond(failure, invalid("Request body is missing or malformed", null), headers, status, request);
        }
        var standard = HttpStatus.resolve(status.value());
        var response = status.value() == 404 ? ApiResponse.error(CommonErrorCode.NOT_FOUND)
                : invalid(standard == null ? "Request failed" : standard.getReasonPhrase(), null);
        return respond(failure, response, headers, status, request);
    }

    private ResponseEntity<Object> respond(Exception failure, ApiResponse<?> body, HttpHeaders headers,
                                            HttpStatusCode status, WebRequest request) {
        return super.handleExceptionInternal(failure, body, headers, status, request);
    }

    private static ApiResponse<List<FieldViolation>> invalid(String message, List<FieldViolation> errors) {
        return new ApiResponse<>(errors, CommonErrorCode.INVALID_INPUT.getErrorCode(), message, TraceIds.current());
    }

    private static FieldViolation violation(String fallback, ObjectError error) {
        return violation(error instanceof FieldError field ? field.getField() : fallback, error.getCode());
    }

    private static String constraintCode(MessageSourceResolvable error) {
        var codes = error.getCodes();
        return codes == null || codes.length == 0 ? null : codes[codes.length - 1];
    }

    private static FieldViolation violation(String field, String code) {
        String safeCode = code == null ? "Invalid" : code;
        String message = switch (safeCode) {
            case "NotBlank", "NotNull", "NotEmpty" -> "Value is required";
            case "Size" -> "Size is outside the allowed range";
            case "Min", "Max", "DecimalMin", "DecimalMax" -> "Value is outside the allowed range";
            case "Email", "Pattern", "typeMismatch" -> "Value has an invalid format";
            default -> "Value is invalid";
        };
        return new FieldViolation(field, safeCode, message);
    }
}
