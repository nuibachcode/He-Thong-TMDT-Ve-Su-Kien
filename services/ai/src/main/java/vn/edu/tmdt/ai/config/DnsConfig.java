package vn.edu.tmdt.ai.config;

import java.time.Duration;
import org.springframework.boot.autoconfigure.web.reactive.function.client.ReactorNettyHttpClientMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Reactor Netty caches DNS answers for the record's TTL (Docker answers 600 seconds), so after the
 * catalog container is recreated the AI service would keep calling its old IP. Cap the cache.
 */
@Configuration
public class DnsConfig {

    @Bean
    public ReactorNettyHttpClientMapper shortDnsCache() {
        return client -> client.resolver(spec -> spec
                .cacheMaxTimeToLive(Duration.ofSeconds(5))
                .cacheNegativeTimeToLive(Duration.ZERO));
    }
}
