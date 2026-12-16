package com.phat.common.autoconfigure.configuration;

import com.phat.common.aop.aspect.AuditLogAspect;
import com.phat.common.aop.aspect.ExecutionTimeAspect;
import com.phat.common.aop.audit.AuditEventPublisher;
import com.phat.common.aop.expression.SpelExpressionResolver;
import com.phat.common.context.provider.CurrentUserProvider;
import com.phat.common.properties.AuditProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.slf4j.LoggerFactory;
import org.springframework.util.function.SingletonSupplier;

import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@AutoConfiguration(after = AopAutoConfiguration.class)
@ConditionalOnClass(name = {"org.springframework.aop.aspectj.annotation.AnnotationAwareAspectJAutoProxyCreator",
        "org.aspectj.weaver.Advice", "org.aspectj.lang.annotation.Aspect"})
@ConditionalOnProperty(name = {"spring.aop.auto", "common.aop.enabled"}, matchIfMissing = true, havingValue = "true")
public class CommonAopAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "common.aop.execution-time.enabled", havingValue = "true", matchIfMissing = true)
    ExecutionTimeAspect executionTimeAspect(ObjectProvider<ExecutionTimeAspect.Recorder> recorders) {
        return new ExecutionTimeAspect(recorders.getIfUnique(() -> ExecutionTimeAspect.LOG));
    }

    /** Records common.execution.time when the consumer has Micrometer, for example through Actuator. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    @ConditionalOnProperty(name = "common.aop.execution-time.enabled", havingValue = "true", matchIfMissing = true)
    static class ExecutionTimeMetricsConfiguration {
        @Bean
        @ConditionalOnMissingBean(ExecutionTimeAspect.Recorder.class)
        ExecutionTimeAspect.Recorder commonExecutionTimeRecorder(ObjectProvider<MeterRegistry> registries) {
            // Resolved lazily: the registry may be created after the aspect.
            var registry = SingletonSupplier.of(registries::getIfUnique);
            return (type, method, durationNanos, success) -> {
                ExecutionTimeAspect.LOG.record(type, method, durationNanos, success);
                MeterRegistry meters = registry.get();
                if (meters == null) return;
                Timer.builder("common.execution.time")
                        .tag("class", type.getName())
                        .tag("method", method)
                        .tag("outcome", success ? "SUCCESS" : "ERROR")
                        .register(meters)
                        .record(durationNanos, TimeUnit.NANOSECONDS);
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AuditProperties.class)
    @ConditionalOnProperty(name = "common.aop.audit.enabled", havingValue = "true", matchIfMissing = true)
    static class AuditConfiguration {
        @Bean
        @ConditionalOnMissingBean
        CurrentUserProvider currentUserProvider() {
            return () -> null;
        }

        @Bean
        @ConditionalOnMissingBean
        SpelExpressionResolver spelExpressionResolver() {
            return new SpelExpressionResolver();
        }

        @Bean
        @ConditionalOnMissingBean
        AuditEventPublisher auditEventPublisher() {
            var logger = LoggerFactory.getLogger(AuditEventPublisher.class);
            return event -> logger.info("action={} actor={} target={} traceId={} outcome={}",
                    event.action(), event.actor(), event.target(), event.traceId(), event.outcome());
        }

        @Bean
        @ConditionalOnMissingBean
        AuditLogAspect auditLogAspect(AuditEventPublisher publisher, CurrentUserProvider users,
                                      SpelExpressionResolver resolver, AuditProperties properties) {
            return new AuditLogAspect(publisher, users, resolver, properties.traceIdKey());
        }
    }
}
