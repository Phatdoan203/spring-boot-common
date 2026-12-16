package com.phat.common.aop.audit;

import java.util.Objects;

/** Outcome describes proxy invocation, not durability of an enclosing transaction. */
public final class AuditEvent {
    private final String action;
    private final String actor;
    private final String target;
    private final String traceId;
    private final Outcome outcome;

    public AuditEvent(String action, String actor, String target, String traceId, Outcome outcome) {
        this.action = action;
        this.actor = actor;
        this.target = target;
        this.traceId = traceId;
        this.outcome = outcome;
    }

    public String getAction() {
        return action;
    }

    public String action() {
        return action;
    }

    public String getActor() {
        return actor;
    }

    public String actor() {
        return actor;
    }

    public String getTarget() {
        return target;
    }

    public String target() {
        return target;
    }

    public String getTraceId() {
        return traceId;
    }

    public String traceId() {
        return traceId;
    }

    public Outcome getOutcome() {
        return outcome;
    }

    public Outcome outcome() {
        return outcome;
    }

    @Override
    public boolean equals(Object value) {
        return value instanceof AuditEvent other
                && Objects.equals(action, other.action)
                && Objects.equals(actor, other.actor)
                && Objects.equals(target, other.target)
                && Objects.equals(traceId, other.traceId)
                && Objects.equals(outcome, other.outcome);
    }

    @Override
    public int hashCode() {
        return Objects.hash(action, actor, target, traceId, outcome);
    }

    @Override
    public String toString() {
        return "AuditEvent[action=" + action
                + ", actor=" + actor
                + ", target=" + target
                + ", traceId=" + traceId
                + ", outcome=" + outcome
                + "]";
    }

    public enum Outcome { RETURNED, THREW }
}
