package vn.edu.tmdt.gateway;

import java.time.Duration;
import org.springframework.boot.autoconfigure.web.reactive.function.client.ReactorNettyHttpClientMapper;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.netty.http.client.HttpClient;

/**
 * Reactor Netty caches DNS answers for as long as the record's TTL (Docker answers 600 seconds).
 * When a service container is recreated during an update it gets a new IP, and the gateway would
 * keep calling the old one for minutes. Capping the cache makes the new container reachable
 * within seconds of starting.
 */
@Configuration
public class DnsConfig {

    static final Duration MAX_DNS_CACHE = Duration.ofSeconds(5);
    static final Duration DNS_QUERY_TIMEOUT = Duration.ofMillis(1500);

    static HttpClient shortDnsCache(HttpClient client) {
        // Docker's DNS answers in milliseconds; a stopped container's name is otherwise forwarded to the
        // host's DNS and the lookup hangs for seconds before the gateway can answer 503.
        return client.resolver(spec -> spec
                .queryTimeout(DNS_QUERY_TIMEOUT)
                .cacheMaxTimeToLive(MAX_DNS_CACHE)
                .cacheNegativeTimeToLive(Duration.ZERO));
    }

    /** HTTP client the gateway uses to forward requests to the services. */
    @Bean
    public HttpClientCustomizer shortDnsCacheForRoutes() {
        return DnsConfig::shortDnsCache;
    }

    /** HTTP client behind WebClient.Builder, used to ask identity about account status. */
    @Bean
    public ReactorNettyHttpClientMapper shortDnsCacheForWebClient() {
        return DnsConfig::shortDnsCache;
    }
}
