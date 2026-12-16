package com.phat.common.autoconfigure.configuration;

import com.phat.common.async.CommonTaskExecutor;
import com.phat.common.properties.CommonAsyncProperties;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import java.util.Map;

@AutoConfiguration(afterName = "org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration")
@ConditionalOnProperty(name = "common.async.enabled", havingValue = "true")
@EnableConfigurationProperties(CommonAsyncProperties.class)
public class CommonAsyncAutoConfiguration {
    public static final String EXECUTOR_NAME = "commonTaskExecutor";

    @Bean(name = EXECUTOR_NAME, defaultCandidate = false)
    @ConditionalOnMissingBean(name = EXECUTOR_NAME)
    CommonTaskExecutor commonTaskExecutor(CommonAsyncProperties properties) {
        return new CommonTaskExecutor(properties);
    }

    @Bean
    static BeanDefinitionRegistryPostProcessor commonNamedExecutorRegistrar(Environment environment) {
        return registry -> {
            Map<String, CommonAsyncProperties> executors = Binder.get(environment)
                    .bind("common.async.executors", Bindable.mapOf(String.class, CommonAsyncProperties.class))
                    .orElseGet(Map::of);
            executors.forEach((name, properties) -> {
                if (!name.matches("[a-zA-Z][a-zA-Z0-9_-]*") || name.equals(EXECUTOR_NAME)) {
                    throw new IllegalArgumentException("Invalid common.async.executors bean name: " + name);
                }
                if (!registry.isBeanNameInUse(name)) {
                    var definition = new RootBeanDefinition(CommonTaskExecutor.class);
                    definition.setDefaultCandidate(false);
                    definition.getConstructorArgumentValues().addIndexedArgumentValue(0, properties);
                    registry.registerBeanDefinition(name, definition);
                }
            });
        };
    }
}
