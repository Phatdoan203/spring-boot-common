package com.phat.common.async;

import com.phat.common.context.RequestContextHolder;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

import java.util.Map;

public final class RequestContextTaskDecorator implements TaskDecorator {
    @Override
    public Runnable decorate(Runnable task) {
        var submittedContext = RequestContextHolder.current();
        var submittedMdc = MDC.getCopyOfContextMap();
        return () -> {
            var previousMdc = MDC.getCopyOfContextMap();
            try (var ignored = RequestContextHolder.open(submittedContext)) {
                restoreMdc(submittedMdc);
                task.run();
            } finally {
                restoreMdc(previousMdc);
            }
        };
    }

    private static void restoreMdc(Map<String, String> values) {
        if (values == null) MDC.clear();
        else MDC.setContextMap(values);
    }
}
