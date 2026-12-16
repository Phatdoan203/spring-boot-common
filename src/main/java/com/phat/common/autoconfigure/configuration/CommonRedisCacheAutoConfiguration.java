package com.phat.common.autoconfigure.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.phat.common.properties.RedisCacheProperties;
import org.springframework.beans.factory.ObjectProvider;
import com.phat.common.redis.CacheService;
import com.phat.common.redis.RedisCacheService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;

@AutoConfiguration(afterName = "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration")
@ConditionalOnClass(name = {"org.springframework.data.redis.core.StringRedisTemplate",
        "com.fasterxml.jackson.databind.json.JsonMapper", "com.fasterxml.jackson.datatype.jsr310.JavaTimeModule"})
@ConditionalOnProperty(prefix = "common.cache.redis", name = "enabled", havingValue = "true")
@ConditionalOnSingleCandidate(StringRedisTemplate.class)
@ConditionalOnMissingBean(CacheService.class)
@EnableConfigurationProperties(RedisCacheProperties.class)
public class CommonRedisCacheAutoConfiguration {
    @Bean
    CacheService commonRedisCacheService(StringRedisTemplate redis, RedisCacheProperties properties,
                                         ObjectProvider<ObjectMapper> mappers) {
        ObjectMapper mapper = mappers.getIfUnique();
        return mapper == null ? new RedisCacheService(redis, properties) : new RedisCacheService(redis, properties, mapper);
    }
}
