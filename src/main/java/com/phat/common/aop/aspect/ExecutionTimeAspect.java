package com.phat.common.aop.aspect;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.ClassUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.util.Objects;

@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 2)
public class ExecutionTimeAspect {
    private static final Logger log = LoggerFactory.getLogger(ExecutionTimeAspect.class);

    /** Receives one measurement per proxied call. Never sees arguments, results or error details. */
    @FunctionalInterface
    public interface Recorder {
        void record(Class<?> type, String method, long durationNanos, boolean success);
    }

    /** Default recorder: one DEBUG line per call. Auto-configuration adds a Micrometer timer when available. */
    public static final Recorder LOG = (type, method, durationNanos, success) ->
            log.debug("class={} method={} durationNs={} status={}",
                    type.getName(), method, durationNanos, success ? "SUCCESS" : "ERROR");

    private final Recorder recorder;

    public ExecutionTimeAspect() {
        this(LOG);
    }

    public ExecutionTimeAspect(Recorder recorder) {
        this.recorder = Objects.requireNonNull(recorder);
    }

    @Around("@annotation(com.phat.common.aop.annotation.ExecutionTime)")
    public Object measure(ProceedingJoinPoint invocation) throws Throwable {
        long start = System.nanoTime();
        boolean success = false;
        try {
            Object result = invocation.proceed();
            success = true;
            return result;
        } finally {
            long duration = System.nanoTime() - start;
            try {
                recorder.record(ClassUtils.getUserClass(invocation.getTarget()),
                        invocation.getSignature().getName(), duration, success);
            } catch (RuntimeException failure) {
                // Measurement must never replace the method's own result or exception.
                log.warn("Execution time recording failed ({})", failure.getClass().getSimpleName());
            }
        }
    }
}
