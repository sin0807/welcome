package com.example.demo.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 集中绑定 application.yml 的 app.* 配置。
 * 为什么集中配置：LLM 的 provider/Key/超时、限流阈值、CORS 白名单都能通过环境变量覆盖，
 * 敏感信息（Key/Secret）不写死在代码里。
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        Moderation moderation,
        Cors cors,
        Ratelimit ratelimit,
        Demo demo) {

    public record Jwt(String secret, long expireHours) {}

    public record Moderation(boolean enabled, String mode, String provider, String baseUrl,
                             String apiKey, String model, long timeoutMs, int maxRetries,
                             String promptVersion) {}

    public record Cors(List<String> allowedOrigins) {}

    public record Ratelimit(int registerPerMinute, int loginPerMinute) {}

    public record Demo(String vipUsername, String vipPassword) {}
}
