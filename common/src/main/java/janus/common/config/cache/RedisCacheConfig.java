package janus.common.config.cache;

import janus.common.cache.TenantIssuerCache;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.util.Map;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RedisCacheProperties.class)
public class RedisCacheConfig {

    @Bean
    private CacheManager cacheManager(RedisConnectionFactory connectionFactory, RedisCacheProperties properties) {
        var issuerCache = RedisCacheConfiguration.defaultCacheConfig()
                .disableCachingNullValues()
                .computePrefixWith(name -> properties.namespace() + ":" + name + "::")
                .serializeValuesWith(SerializationPair.fromSerializer(RedisSerializer.string()))
                .entryTtl(properties.tenantIssuerTtl());

        return RedisCacheManager.builder(connectionFactory)
                .withInitialCacheConfigurations(Map.of(TenantIssuerCache.NAME, issuerCache))
                .disableCreateOnMissingCache()
                .build();
    }

    @Bean
    private TenantIssuerCache tenantIssuerCache(CacheManager cacheManager) {
        return new TenantIssuerCache(cacheManager.getCache(TenantIssuerCache.NAME));
    }
}
