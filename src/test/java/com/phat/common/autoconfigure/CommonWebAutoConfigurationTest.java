package com.phat.common.autoconfigure;

import com.phat.common.controller.GlobalExceptionHandler;
import com.phat.common.controller.BusinessErrorHttpStatusResolver;
import com.phat.common.context.RequestContextFilter;
import com.phat.common.core.error.ErrorCode;
import com.phat.common.core.exception.BusinessException;
import com.phat.common.autoconfigure.configuration.CommonWebAutoConfiguration;
import com.phat.common.autoconfigure.configuration.CommonRequestContextAutoConfiguration;
import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.HttpStatus;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.context.request.WebRequest;

import java.util.Map;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommonWebAutoConfigurationTest {
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({CommonWebAutoConfiguration.class, CommonRequestContextAutoConfiguration.class})
    static class Consumer {}

    enum ItemError implements ErrorCode {
        OUT_OF_STOCK;

        public String getErrorCode() { return "ITEM_001"; }
        public String getErrorDescription() { return "Item is out of stock"; }
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomStatus {
        @Bean
        BusinessErrorHttpStatusResolver itemErrors() {
            return failure -> failure.getErrorCode().equals("ITEM_001") ? HttpStatus.CONFLICT : null;
        }
    }

    @Test
    void createsServletAdviceAndCanDisableIt() {
        for (boolean enabled : new boolean[]{true, false}) {
            try (var context = new AnnotationConfigWebApplicationContext()) {
                context.setServletContext(servletContext());
                context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                        "common.web.exception-handler.enabled", enabled,
                        "common.web.request-context.enabled", enabled)));
                context.register(Consumer.class);
                context.refresh();
                assertEquals(enabled ? 1 : 0, context.getBeansOfType(GlobalExceptionHandler.class).size());
                assertEquals(enabled ? 1 : 0, context.getBeansOfType(RequestContextFilter.class).size());
                assertEquals(enabled, context.containsBean("commonRequestContextRegistration"));
            }
        }
    }

    @Test
    void usesConsumerErrorCodeAndStatus() {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(servletContext());
            context.register(Consumer.class, CustomStatus.class);
            context.refresh();
            var handler = context.getBean(GlobalExceptionHandler.class);
            var request = mock(WebRequest.class, withSettings().mockMaker(MockMakers.PROXY));
            var response = handler.business(new BusinessException(ItemError.OUT_OF_STOCK), request);
            assertEquals(409, response.getStatusCode().value());
            var body = assertInstanceOf(com.phat.common.response.ApiResponse.class, response.getBody());
            assertEquals("ITEM_001", body.getErrorCode());
            assertEquals("Item is out of stock", body.getMessage());
        }
    }

    private static ServletContext servletContext() {
        var servlet = mock(ServletContext.class, withSettings().mockMaker(MockMakers.PROXY));
        when(servlet.getInitParameterNames()).thenAnswer(call -> Collections.emptyEnumeration());
        when(servlet.getAttributeNames()).thenAnswer(call -> Collections.emptyEnumeration());
        return servlet;
    }
}
