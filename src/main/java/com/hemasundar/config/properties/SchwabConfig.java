package com.hemasundar.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties holding Charles Schwab OAuth application credentials bound from {@code schwab.*}.
 */
@Component
@ConfigurationProperties(prefix = "schwab")
@Data
public class SchwabConfig {
    private String refreshToken;
    private String appKey;
    private String appSecret;
}
