package com.store.cache;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.net.URI;
import java.time.Duration;

@Configuration
@ConditionalOnProperty(name = "store.redis.enabled", havingValue = "true", matchIfMissing = true)
public class RedisConfig {

    @Bean
    @Primary
    public RedisConnectionFactory redisConnectionFactory(
            @Value("${REDIS_URL:}") String redisUrl,
            @Value("${REDIS_HOST:localhost}") String host,
            @Value("${REDIS_PORT:6379}") int port,
            @Value("${REDIS_PASSWORD:}") String password,
            @Value("${REDIS_SSL:false}") boolean sslEnabled) {

        RedisStandaloneConfiguration config = new RedisStandaloneConfiguration();
        boolean useSsl = sslEnabled;

        if (redisUrl != null && !redisUrl.trim().isEmpty()) {
            URI uri = URI.create(redisUrl.trim());
            config.setHostName(uri.getHost());
            config.setPort(uri.getPort() > 0 ? uri.getPort() : 6379);
            if (uri.getUserInfo() != null && uri.getUserInfo().contains(":")) {
                String[] parts = uri.getUserInfo().split(":", 2);
                if (parts.length == 2 && !parts[1].isEmpty()) {
                    config.setPassword(parts[1]);
                }
            } else if (uri.getUserInfo() != null && !uri.getUserInfo().isEmpty()) {
                config.setPassword(uri.getUserInfo());
            }
            if ("rediss".equalsIgnoreCase(uri.getScheme())) {
                useSsl = true;
            }
        } else {
            config.setHostName(host);
            config.setPort(port);
            if (password != null && !password.isEmpty()) {
                config.setPassword(password);
            }
        }

        LettuceClientConfiguration.LettuceClientConfigurationBuilder builder = LettuceClientConfiguration.builder()
                .commandTimeout(Duration.ofMillis(2000))
                .clientOptions(ClientOptions.builder()
                        .socketOptions(SocketOptions.builder()
                                .connectTimeout(Duration.ofMillis(2000))
                                .build())
                        .build());

        if (useSsl) {
            builder.useSsl();
        }

        LettuceConnectionFactory factory = new LettuceConnectionFactory(config, builder.build());
        factory.setValidateConnection(false);
        return factory;
    }

    @Bean
    @Primary
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }
}
