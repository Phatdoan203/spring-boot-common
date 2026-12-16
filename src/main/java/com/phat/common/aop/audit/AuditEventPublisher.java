package com.phat.common.aop.audit;

@FunctionalInterface
public interface AuditEventPublisher {
    void publish(AuditEvent event);
}
