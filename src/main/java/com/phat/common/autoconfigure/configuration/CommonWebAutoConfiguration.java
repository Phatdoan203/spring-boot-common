package com.phat.common.autoconfigure.configuration;

import com.phat.common.controller.GlobalExceptionHandler;
import com.phat.common.controller.BusinessErrorHttpStatusResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = {"org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler",
        "jakarta.validation.ConstraintViolationException"})
@ConditionalOnProperty(name = "common.web.exception-handler.enabled", havingValue = "true", matchIfMissing = true)
public class CommonWebAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    GlobalExceptionHandler commonGlobalExceptionHandler(ObjectProvider<BusinessErrorHttpStatusResolver> statuses) {
        return new GlobalExceptionHandler(statuses.getIfUnique(() -> failure -> null));
    }
}
