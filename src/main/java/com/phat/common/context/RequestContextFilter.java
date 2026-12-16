package com.phat.common.context;

import com.phat.common.context.provider.CurrentUserProvider;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

public final class RequestContextFilter extends OncePerRequestFilter {
    private static final String TRACE_HEADER = "X-Trace-Id";
    private static final String MDC_KEY = TraceIds.MDC_KEY;
    private static final String TRACE_ATTRIBUTE = RequestContextFilter.class.getName() + ".traceId";
    private static final Pattern TRACE = Pattern.compile("[A-Za-z0-9_.-]{1,128}");
    private final CurrentUserProvider users;

    public RequestContextFilter(CurrentUserProvider users) {
        this.users = users;
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String trace = traceId(request);
        var principal = request.getUserPrincipal();
        String actor = users == null ? null : users.currentUserId();
        if (actor == null && principal != null) actor = principal.getName();
        var previousMdc = MDC.getCopyOfContextMap();
        try (var ignored = RequestContextHolder.open(new RequestContext(trace, actor))) {
            MDC.put(MDC_KEY, trace);
            response.setHeader(TRACE_HEADER, trace);
            chain.doFilter(request, response);
        } finally {
            if (previousMdc == null) MDC.clear();
            else MDC.setContextMap(previousMdc);
        }
    }

    private static String traceId(HttpServletRequest request) {
        if (request.getAttribute(TRACE_ATTRIBUTE) instanceof String existing && TRACE.matcher(existing).matches()) {
            return existing;
        }
        // A trace already in MDC comes from Micrometer Tracing; reuse it so logs match the distributed trace.
        String tracing = MDC.get(MDC_KEY);
        String header = request.getHeader(TRACE_HEADER);
        String trace = tracing != null && TRACE.matcher(tracing).matches() ? tracing
                : header != null && TRACE.matcher(header).matches() ? header : UUID.randomUUID().toString();
        request.setAttribute(TRACE_ATTRIBUTE, trace);
        return trace;
    }
}
