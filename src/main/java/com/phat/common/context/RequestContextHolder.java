package com.phat.common.context;

public final class RequestContextHolder {
    private static final ThreadLocal<RequestContext> CURRENT = new ThreadLocal<>();

    private RequestContextHolder() {}

    /** Returns null outside a context scope. */
    public static RequestContext current() {
        return CURRENT.get();
    }

    /** Restores the previous context when closed on the same thread. */
    public static Scope open(RequestContext context) {
        RequestContext previous = CURRENT.get();
        set(context);
        return () -> set(previous);
    }

    private static void set(RequestContext context) {
        if (context == null) CURRENT.remove();
        else CURRENT.set(context);
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
