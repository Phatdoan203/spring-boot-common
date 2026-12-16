package com.phat.common.autoconfigure.configuration;

import com.phat.common.context.RequestContextFilter;
import com.phat.common.context.provider.CurrentUserProvider;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

@AutoConfiguration(after = CommonAopAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = {"jakarta.servlet.Filter", "org.springframework.web.filter.OncePerRequestFilter"})
@ConditionalOnProperty(name = "common.web.request-context.enabled", havingValue = "true")
public class CommonRequestContextAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(RequestContextFilter.class)
    RequestContextFilter commonRequestContextFilter(ObjectProvider<CurrentUserProvider> users) {
        return new RequestContextFilter(users.getIfUnique());
    }

    @Bean
    @ConditionalOnMissingBean(name = "commonRequestContextRegistration")
    FilterRegistrationBean<RequestContextFilter> commonRequestContextRegistration(RequestContextFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.LOWEST_PRECEDENCE - 100);
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        return registration;
    }
}
