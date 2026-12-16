package com.phat.common.context;

import jakarta.servlet.ServletException;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.slf4j.MDC;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RequestContextFilterTest {
    @Test
    void restoresScopeOnFailureAndIgnoresUntrustedActorHeader() throws Exception {
        var request = mock(HttpServletRequest.class, withSettings().mockMaker(MockMakers.PROXY));
        var response = mock(HttpServletResponse.class, withSettings().mockMaker(MockMakers.PROXY));
        when(request.getHeader("X-Trace-Id")).thenReturn("bad trace");
        when(request.getHeader("X-User-Id")).thenReturn("untrusted");
        when(request.getUserPrincipal()).thenReturn(() -> "authenticated");
        var outer = new RequestContext("outer", "outside");
        var filter = new RequestContextFilter(null);
        try (var scope = RequestContextHolder.open(outer); var mdc = MDC.putCloseable("traceId", "outer")) {
            assertThrows(ServletException.class, () -> filter.doFilter(request, response, (req, res) -> {
                var context = RequestContextHolder.current();
                assertEquals("authenticated", context.getActorId());
                assertEquals("outer", context.getTraceId(), "trace already in MDC is reused");
                assertEquals(context.getTraceId(), MDC.get("traceId"));
                verify(response).setHeader("X-Trace-Id", context.getTraceId());
                MDC.put("downstream", "should be cleared");
                throw new ServletException("simulated");
            }));
            assertSame(outer, RequestContextHolder.current());
            assertEquals("outer", MDC.get("traceId"));
            assertNull(MDC.get("downstream"));
        }
        assertNull(RequestContextHolder.current());
        assertNull(MDC.get("traceId"));
    }

    @Test
    void tracingIdWinsOverClientHeaderAndInvalidHeaderGetsNewId() throws Exception {
        var response = mock(HttpServletResponse.class, withSettings().mockMaker(MockMakers.PROXY));
        var filter = new RequestContextFilter(null);
        var withTracing = mock(HttpServletRequest.class, withSettings().mockMaker(MockMakers.PROXY));
        when(withTracing.getHeader("X-Trace-Id")).thenReturn("client-trace");
        try (var tracing = MDC.putCloseable("traceId", "4bf92f3577b34da6a3ce929d0e0e4736")) {
            filter.doFilter(withTracing, response, (req, res) ->
                    assertEquals("4bf92f3577b34da6a3ce929d0e0e4736", RequestContextHolder.current().getTraceId()));
        }
        var invalid = mock(HttpServletRequest.class, withSettings().mockMaker(MockMakers.PROXY));
        when(invalid.getHeader("X-Trace-Id")).thenReturn("bad trace");
        filter.doFilter(invalid, response, (req, res) ->
                assertTrue(MDC.get("traceId").matches("[0-9a-f-]{36}")));
        assertNull(MDC.get("traceId"));
    }

    @Test
    void asyncDispatchKeepsTheOriginalTraceAndCleansTheThread() throws Exception {
        var request = mock(HttpServletRequest.class, withSettings().mockMaker(MockMakers.PROXY));
        var response = mock(HttpServletResponse.class, withSettings().mockMaker(MockMakers.PROXY));
        var attributes = new java.util.HashMap<String, Object>();
        when(request.getAttribute(anyString())).thenAnswer(call -> attributes.get(call.getArgument(0)));
        doAnswer(call -> attributes.put(call.getArgument(0), call.getArgument(1)))
                .when(request).setAttribute(anyString(), any());
        doAnswer(call -> attributes.remove(call.getArgument(0))).when(request).removeAttribute(anyString());
        when(request.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        when(request.getHeader("X-Trace-Id")).thenReturn("accepted-trace");
        var filter = new RequestContextFilter(() -> "authenticated");
        filter.doFilter(request, response, (req, res) -> assertEquals("accepted-trace", MDC.get("traceId")));
        assertNull(RequestContextHolder.current());
        when(request.getDispatcherType()).thenReturn(DispatcherType.ASYNC);
        when(request.getHeader("X-Trace-Id")).thenReturn("different-trace");
        filter.doFilter(request, response, (req, res) -> {
            assertEquals("accepted-trace", MDC.get("traceId"));
            assertEquals("authenticated", RequestContextHolder.current().getActorId());
        });
        verify(response, times(2)).setHeader("X-Trace-Id", "accepted-trace");
        assertNull(RequestContextHolder.current());
        assertNull(MDC.get("traceId"));
    }
}
