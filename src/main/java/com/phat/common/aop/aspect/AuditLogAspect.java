package com.phat.common.aop.aspect;

import com.phat.common.aop.annotation.AuditLog;
import com.phat.common.aop.audit.AuditEvent;
import com.phat.common.aop.audit.AuditEventPublisher;
import com.phat.common.aop.expression.SpelExpressionResolver;
import com.phat.common.context.provider.CurrentUserProvider;
import com.phat.common.context.RequestContextHolder;
import com.phat.common.context.TraceIds;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.util.regex.Pattern;

@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 1)
public class AuditLogAspect {
    private static final Logger log = LoggerFactory.getLogger(AuditLogAspect.class);
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_.:@-]{1,128}");
    private final AuditEventPublisher publisher;
    private final CurrentUserProvider users;
    private final SpelExpressionResolver resolver;
    private final String traceIdKey;

    public AuditLogAspect(AuditEventPublisher publisher, CurrentUserProvider users, SpelExpressionResolver resolver) {
        this(publisher, users, resolver, TraceIds.MDC_KEY);
    }

    public AuditLogAspect(AuditEventPublisher publisher, CurrentUserProvider users,
                          SpelExpressionResolver resolver, String traceIdKey) {
        this.publisher = publisher;
        this.users = users;
        this.resolver = resolver;
        this.traceIdKey = traceIdKey;
    }

    @Around(value = "@annotation(audit)", argNames = "invocation,audit")
    public Object record(ProceedingJoinPoint invocation, AuditLog audit) throws Throwable {
        String actor = null;
        String target = null;
        String mdcTrace = MDC.get(traceIdKey);
        String trace = identifier(mdcTrace != null ? mdcTrace : TraceIds.current());
        try {
            String userId = users.currentUserId();
            var request = RequestContextHolder.current();
            actor = identifier(userId == null && request != null ? request.getActorId() : userId);
        } catch (RuntimeException unavailable) {
            log.warn("Audit actor unavailable");
        }
        try {
            var signature = (MethodSignature) invocation.getSignature();
            var method = AopUtils.getMostSpecificMethod(signature.getMethod(), invocation.getTarget().getClass());
            target = identifier(resolver.resolve(audit.target(), method, invocation.getArgs()));
        } catch (RuntimeException unavailable) {
            log.warn("Audit target unavailable");
        }

        var outcome = AuditEvent.Outcome.THREW;
        try {
            Object result = invocation.proceed();
            outcome = AuditEvent.Outcome.RETURNED;
            return result;
        } finally {
            try {
                publisher.publish(new AuditEvent(audit.action(), actor, target, trace, outcome));
            } catch (RuntimeException unavailable) {
                log.warn("Audit event publication failed");
            }
        }
    }

    private static String identifier(String value) {
        return value != null && ID.matcher(value).matches() ? value : null;
    }
}
