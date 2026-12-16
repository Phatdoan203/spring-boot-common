package com.phat.common.autoconfigure.configuration;

import com.phat.common.async.CommonTaskExecutor;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;

@AutoConfiguration(after = CommonAsyncAutoConfiguration.class)
@ConditionalOnClass(name = "io.micrometer.core.instrument.binder.MeterBinder")
public class CommonAsyncMetricsAutoConfiguration {
    @Bean
    MeterBinder commonAsyncMeterBinder(ListableBeanFactory beans) {
        return registry -> beans.getBeansOfType(CommonTaskExecutor.class)
                .forEach((name, executor) -> bind(registry, name, executor));
    }

    private static void bind(MeterRegistry registry, String name, CommonTaskExecutor executor) {
        Gauge.builder("common.async.active", executor, CommonTaskExecutor::getActiveCount).tag("executor", name)
                .register(registry);
        Gauge.builder("common.async.queued", executor, CommonTaskExecutor::getQueueSize).tag("executor", name)
                .register(registry);
        FunctionCounter.builder("common.async.completed", executor, CommonTaskExecutor::getCompletedCount)
                .tag("executor", name).register(registry);
        FunctionCounter.builder("common.async.rejected", executor, CommonTaskExecutor::getRejectedCount)
                .tag("executor", name).register(registry);
    }
}
