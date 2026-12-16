package com.phat.common.context;

import org.slf4j.MDC;

/** Single source for the trace ID written to logs and API responses. */
public final class TraceIds {
    /** MDC key shared with Micrometer Tracing, so logs and responses carry the same trace. */
    public static final String MDC_KEY = "traceId";

    private TraceIds() {}

    /** Prefers the MDC value seen by logs, then the request context. Returns null when neither has one. */
    public static String current() {
        String trace = MDC.get(MDC_KEY);
        if (trace != null) return trace;
        var context = RequestContextHolder.current();
        return context == null ? null : context.getTraceId();
    }
}
