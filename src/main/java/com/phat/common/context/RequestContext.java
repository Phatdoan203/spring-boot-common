package com.phat.common.context;

/** Immutable request metadata. The caller supplies any authenticated actor ID. */
public final class RequestContext {
    private final String traceId;
    private final String actorId;

    public RequestContext(String traceId, String actorId) {
        this.traceId = traceId;
        this.actorId = actorId;
    }

    public String getTraceId() { return traceId; }

    public String getActorId() { return actorId; }
}
