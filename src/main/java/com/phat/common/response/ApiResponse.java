package com.phat.common.response;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

import com.phat.common.core.error.ErrorCode;
import com.phat.common.context.TraceIds;

public final class ApiResponse<T> {
    private final T data;
    private final String errorCode;
    private final String message;
    private final String traceId;

    @JsonCreator
    public ApiResponse(
        @JsonProperty("data") T data,
        @JsonProperty("errorCode") String errorCode,
        @JsonProperty("message") String message,
        @JsonProperty("traceId") String traceId) {
        this.data = data;
        this.errorCode = errorCode;
        this.message = message;
        this.traceId = traceId;
    }

    public T getData() {
        return data;
    }

    public T data() {
        return data;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String errorCode() {
        return errorCode;
    }

    public String getMessage() {
        return message;
    }

    public String message() {
        return message;
    }

    public String getTraceId() {
        return traceId;
    }

    public String traceId() {
        return traceId;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof ApiResponse<?> other
                && Objects.equals(data, other.data)
                && Objects.equals(errorCode, other.errorCode)
                && Objects.equals(message, other.message)
                && Objects.equals(traceId, other.traceId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(data, errorCode, message, traceId);
    }

    @Override
    public String toString() {
        return "ApiResponse[data=" + data
                + ", errorCode=" + errorCode
                + ", message=" + message
                + ", traceId=" + traceId
                + "]";
    }

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(data, null, null, TraceIds.current());
    }

    public static ApiResponse<Void> error(ErrorCode error) {
        return new ApiResponse<>(null, error.getErrorCode(), error.getErrorDescription(), TraceIds.current());
    }
}
